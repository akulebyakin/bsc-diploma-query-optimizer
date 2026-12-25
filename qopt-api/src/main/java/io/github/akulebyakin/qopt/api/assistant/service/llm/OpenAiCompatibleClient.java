package io.github.akulebyakin.qopt.api.assistant.service.llm;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A model behind an OpenAI-compatible {@code POST {baseUrl}/chat/completions} with tool calling, over the JDK
 * {@link HttpClient} (ADR 0046): OpenAI itself, Google Gemini through its OpenAI-compatible endpoint, or a local server
 * with the same protocol. Spring AI was not added: this is the only call the assistant needs. The request uses the
 * system proxy settings, has one timeout for the whole call and never retries; retries and the fallback belong to
 * {@link ModelRouter}.
 */
public class OpenAiCompatibleClient implements LlmClient {

    private static final int MAX_ERROR_BODY = 300;
    private static final int MAX_TOOL_NAME = 64;

    private final AssistantProperties.Model settings;
    private final HttpClient http;
    private final JsonMapper json;
    private final URI endpoint;

    public OpenAiCompatibleClient(AssistantProperties.Model settings, JsonMapper json) {
        this(settings, json, HttpClient.newBuilder()
                .connectTimeout(settings.timeout())
                .proxy(ProxySelector.getDefault())
                .version(HttpClient.Version.HTTP_1_1)
                .build());
    }

    OpenAiCompatibleClient(AssistantProperties.Model settings, JsonMapper json, HttpClient http) {
        if (!settings.configured()) {
            throw new IllegalArgumentException("model without base URL or id");
        }
        this.settings = settings;
        this.json = json;
        this.http = http;
        String base = settings.baseUrl().strip();
        this.endpoint = URI.create(base.endsWith("/") ? base + "chat/completions" : base + "/chat/completions");
    }

    @Override
    public String model() {
        return settings.model();
    }

    @Override
    public Completion complete(List<ChatMessage> messages, List<ToolSpec> tools) {
        String body = json.writeValueAsString(request(messages, tools));
        HttpRequest.Builder request = HttpRequest.newBuilder(endpoint)
                .timeout(settings.timeout())
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (settings.apiKey() != null && !settings.apiKey().isBlank()) {
            request.header("Authorization", "Bearer " + settings.apiKey().strip());
        }
        HttpResponse<String> response;
        try {
            response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            throw new LlmException(LlmException.Kind.TIMEOUT, "no answer within " + settings.timeout(), e);
        } catch (IOException e) {
            throw new LlmException(LlmException.Kind.SERVER, "connection failed: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException(LlmException.Kind.TIMEOUT, "interrupted", e);
        }
        int status = response.statusCode();
        if (status == 429) {
            throw new LlmException(LlmException.Kind.RATE_LIMITED, "HTTP 429");
        }
        if (status >= 500) {
            throw new LlmException(LlmException.Kind.SERVER, "HTTP " + status);
        }
        if (status != 200) {
            throw new LlmException(LlmException.Kind.CLIENT, "HTTP " + status + ": " + errorType(response.body()));
        }
        return parse(response.body());
    }

    ObjectNode request(List<ChatMessage> messages, List<ToolSpec> tools) {
        ObjectNode root = json.createObjectNode();
        root.put("model", settings.model());
        ArrayNode list = root.putArray("messages");
        for (ChatMessage m : messages) {
            ObjectNode node = list.addObject();
            node.put("role", m.role().name().toLowerCase(Locale.ROOT));
            if (m.content() == null) {
                node.putNull("content");
            } else {
                node.put("content", m.content());
            }
            if (!m.toolCalls().isEmpty()) {
                ArrayNode calls = node.putArray("tool_calls");
                for (ToolCall c : m.toolCalls()) {
                    ObjectNode call = calls.addObject();
                    call.put("id", c.id());
                    call.put("type", "function");
                    ObjectNode function = call.putObject("function");
                    boolean own = endpoint.toString().equals(c.extraOrigin());
                    function.put("name", own ? c.name() : safeName(c.name()));
                    function.put("arguments", c.arguments());
                    if (c.extraContent() != null && own) {
                        call.set("extra_content", json.readTree(c.extraContent()));
                    }
                }
            }
            if (m.toolCallId() != null) {
                node.put("tool_call_id", m.toolCallId());
            }
        }
        if (!tools.isEmpty()) {
            ArrayNode list2 = root.putArray("tools");
            for (ToolSpec t : tools) {
                ObjectNode tool = list2.addObject();
                tool.put("type", "function");
                ObjectNode function = tool.putObject("function");
                function.put("name", t.name());
                function.put("description", t.description());
                function.set("parameters", json.readTree(t.parametersSchema()));
            }
            root.put("tool_choice", "auto");
        }
        root.put("max_completion_tokens", settings.maxOutputTokens());
        if (settings.reasoningEffort() != null && !settings.reasoningEffort().isBlank()) {
            root.put("reasoning_effort", settings.reasoningEffort().strip());
        }
        return root;
    }

    Completion parse(String body) {
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (JacksonException e) {
            throw new LlmException(LlmException.Kind.INVALID_RESPONSE, "the response is not JSON");
        }
        JsonNode message = root.path("choices").path(0).path("message");
        if (!message.isObject()) {
            throw new LlmException(LlmException.Kind.INVALID_RESPONSE, "the response has no choices[0].message");
        }
        List<ToolCall> calls = new ArrayList<>();
        for (JsonNode call : message.path("tool_calls")) {
            JsonNode function = call.path("function");
            if (!function.path("name").isString()) {
                throw new LlmException(LlmException.Kind.INVALID_RESPONSE, "a tool call without a function name");
            }
            String arguments = function.path("arguments").isString() ? function.path("arguments").asString() : "{}";
            JsonNode extra = call.path("extra_content");
            calls.add(new ToolCall(call.path("id").asString("call-" + calls.size()), function.path("name").asString(),
                    arguments, extra.isObject() ? extra.toString() : null,
                    extra.isObject() ? endpoint.toString() : null));
        }
        String content = message.path("content").isString() ? message.path("content").asString() : null;
        if (calls.isEmpty() && (content == null || content.isBlank())) {
            throw new LlmException(LlmException.Kind.INVALID_RESPONSE, "the response has neither text nor "
                    + "tool calls, finish_reason=" + finishReason(root));
        }
        JsonNode usage = root.path("usage");
        String model = root.path("model").isString() ? root.path("model").asString() : settings.model();
        return new Completion(model, content, calls, usage.path("prompt_tokens").asLong(0),
                usage.path("completion_tokens").asLong(0));
    }

    /**
     * A tool name in the form OpenAI accepts. Gemini sometimes calls a tool that does not exist, with a name like
     * {@code get_verification_ret:}; OpenAI refuses a history with such a name (HTTP 400), so the fallback could not
     * answer.
     */
    private static String safeName(String name) {
        String safe = name.replaceAll("[^a-zA-Z0-9_-]", "_");
        return safe.isEmpty() ? "unknown" : safe.substring(0, Math.min(safe.length(), MAX_TOOL_NAME));
    }

    /** Why the model stopped, for the log; a short word of the provider (for example "length"), never the answer. */
    private static String finishReason(JsonNode root) {
        String reason = root.path("choices").path(0).path("finish_reason").asString("none");
        return reason.substring(0, Math.min(reason.length(), 60));
    }

    /** The provider's error type or code only; the message could echo the request. */
    private String errorType(String body) {
        try {
            JsonNode error = json.readTree(body).path("error");
            String type = error.path("type").asString(error.path("status").asString(error.path("code").asString("")));
            return type.isBlank() ? "error" : type.substring(0, Math.min(type.length(), MAX_ERROR_BODY));
        } catch (JacksonException e) {
            return "error";
        }
    }
}
