package io.github.akulebyakin.qopt.api.assistant.service.llm;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Claude through Anthropic's Messages API, {@code POST {baseUrl}/messages} (ADR 0096). Anthropic's OpenAI-compatible
 * endpoint ignores the effort setting and does not return the model's thinking, which Claude needs back with the tool
 * results; hence a client of its own.
 *
 * <p>The content of a turn that calls tools (thinking blocks with their signatures included) is kept in
 * {@link ToolCall#extraContent()} of the turn's first call and sent back unchanged.
 */
public class AnthropicClient implements LlmClient {

    static final String API_VERSION = "2023-06-01";

    /** Added to the output limit: Claude's thinking counts towards {@code max_tokens}, the limit is for the answer. */
    static final int THINKING_RESERVE = 2000;

    private static final String CONTENT = "content";

    private final AssistantProperties.Model settings;
    private final JsonMapper json;
    private final String endpoint;
    private final ProviderHttp http;

    public AnthropicClient(AssistantProperties.Model settings, JsonMapper json) {
        if (!settings.configured()) {
            throw new IllegalArgumentException("model without base URL or id");
        }
        this.settings = settings;
        this.json = json;
        String base = settings.baseUrl().strip();
        this.endpoint = base.endsWith("/") ? base + "messages" : base + "/messages";
        this.http = new ProviderHttp(URI.create(endpoint), settings.timeout(), json);
    }

    @Override
    public String model() {
        return settings.model();
    }

    @Override
    public Completion complete(List<ChatMessage> messages, List<ToolSpec> tools) {
        return send(request(messages, tools, "auto"));
    }

    /**
     * The tools stay in the request and only their use is switched off: Claude refuses tool calls in the history
     * without their definitions, and thinking blocks after a change of the tools.
     */
    @Override
    public Completion answer(List<ChatMessage> messages, List<ToolSpec> tools) {
        return send(request(messages, tools, "none"));
    }

    private Completion send(ObjectNode request) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("anthropic-version", API_VERSION);
        if (settings.apiKey() != null && !settings.apiKey().isBlank()) {
            headers.put("x-api-key", settings.apiKey().strip());
        }
        return parse(http.post(request, headers));
    }

    private ObjectNode request(List<ChatMessage> messages, List<ToolSpec> tools, String toolChoice) {
        ObjectNode root = json.createObjectNode();
        root.put("model", settings.model());
        root.put("max_tokens", settings.maxOutputTokens() + THINKING_RESERVE);
        String system = messages.stream().filter(m -> m.role() == ChatMessage.Role.SYSTEM).map(ChatMessage::content)
                .collect(Collectors.joining("\n\n"));
        if (!system.isEmpty()) {
            root.put("system", system);
        }
        if (settings.reasoningEffort() != null && !settings.reasoningEffort().isBlank()) {
            root.putObject("output_config").put("effort", settings.reasoningEffort().strip());
        }
        if (!tools.isEmpty()) {
            ArrayNode list = root.putArray("tools");
            for (ToolSpec t : tools) {
                ObjectNode tool = list.addObject();
                tool.put("name", t.name());
                tool.put("description", t.description());
                tool.set("input_schema", json.readTree(t.parametersSchema()));
            }
            root.putObject("tool_choice").put("type", toolChoice);
        }
        ArrayNode list = root.putArray("messages");
        for (ChatMessage m : messages) {
            switch (m.role()) {
                case SYSTEM -> { /* sent as the top-level field */ }
                case USER -> addText(blocks(list, "user"), m.content());
                case ASSISTANT -> addTurn(blocks(list, "assistant"), m);
                case TOOL -> {
                    // all results of a turn go into one user message
                    ObjectNode result = blocks(list, "user").addObject();
                    result.put("type", "tool_result");
                    result.put("tool_use_id", ProviderHttp.safeName(m.toolCallId()));
                    result.put(CONTENT, m.content());
                }
            }
        }
        return root;
    }

    /** The content of the last message when it has this role, else of a new message. */
    private static ArrayNode blocks(ArrayNode messages, String role) {
        if (!messages.isEmpty() && messages.get(messages.size() - 1) instanceof ObjectNode last
                && role.equals(last.path("role").asString()) && last.get(CONTENT) instanceof ArrayNode content) {
            return content;
        }
        return messages.addObject().put("role", role).putArray(CONTENT);
    }

    private void addTurn(ArrayNode blocks, ChatMessage message) {
        ToolCall first = message.toolCalls().isEmpty() ? null : message.toolCalls().getFirst();
        if (first != null && first.extraContent() != null && endpoint.equals(first.extraOrigin())) {
            json.readTree(first.extraContent()).forEach(blocks::add);
            return;
        }
        addText(blocks, message.content());
        for (ToolCall call : message.toolCalls()) {
            ObjectNode use = blocks.addObject();
            use.put("type", "tool_use");
            use.put("id", ProviderHttp.safeName(call.id()));
            use.put("name", ProviderHttp.safeName(call.name()));
            use.set("input", input(call.arguments()));
        }
    }

    private static void addText(ArrayNode blocks, String text) {
        if (text != null && !text.isBlank()) {
            blocks.addObject().put("type", "text").put("text", text);
        }
    }

    /** Another model's arguments are text that may be no JSON object, which Claude refuses. */
    private JsonNode input(String arguments) {
        try {
            JsonNode node = json.readTree(arguments == null || arguments.isBlank() ? "{}" : arguments);
            return node.isObject() ? node : json.createObjectNode();
        } catch (JacksonException e) {
            return json.createObjectNode();
        }
    }

    private Completion parse(JsonNode root) {
        JsonNode content = root.path(CONTENT);
        if (!content.isArray()) {
            throw new LlmException(LlmException.Kind.INVALID_RESPONSE, "the response has no content");
        }
        String stop = root.path("stop_reason").asString("none");
        if ("refusal".equals(stop)) {
            throw new LlmException(LlmException.Kind.INVALID_RESPONSE, "the model declined, category="
                    + root.path("stop_details").path("category").asString("none"));
        }
        List<ToolCall> calls = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (JsonNode block : content) {
            String type = block.path("type").asString("");
            if ("text".equals(type)) {
                text.append(block.path("text").asString(""));
            } else if ("tool_use".equals(type) && "tool_use".equals(stop)) {
                // with any other stop reason the call may be cut off
                calls.add(new ToolCall(block.path("id").asString("call-" + calls.size()),
                        block.path("name").asString("unknown"), block.path("input").toString(),
                        calls.isEmpty() ? content.toString() : null, calls.isEmpty() ? endpoint : null));
            }
        }
        if (calls.isEmpty() && text.toString().isBlank()) {
            throw new LlmException(LlmException.Kind.INVALID_RESPONSE, "the response has neither text nor tool calls, "
                    + "stop_reason=" + stop);
        }
        JsonNode usage = root.path("usage");
        return new Completion(root.path("model").asString(settings.model()), text.isEmpty() ? null : text.toString(),
                calls, usage.path("input_tokens").asLong(0) + usage.path("cache_creation_input_tokens").asLong(0)
                        + usage.path("cache_read_input_tokens").asLong(0), usage.path("output_tokens").asLong(0));
    }
}
