package io.github.akulebyakin.qopt.api.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;
import io.github.akulebyakin.qopt.api.assistant.service.llm.AnthropicClient;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ChatMessage;
import io.github.akulebyakin.qopt.api.assistant.service.llm.Completion;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmException;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolCall;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The Claude client against a local HTTP server that answers in the format of Anthropic's Messages API (ADR 0096). */
class AnthropicClientTest {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<ToolSpec> TOOLS = List.of(new ToolSpec("get_problem", "reads a problem",
            "{\"type\":\"object\",\"properties\":{\"problemId\":{\"type\":\"integer\"}},\"additionalProperties\":false}"));
    static final String TOOL_TURN = """
            {"model":"claude-x","stop_reason":"tool_use","content":[
             {"type":"thinking","thinking":"","signature":"sig-1"},
             {"type":"text","text":"I will look."},
             {"type":"tool_use","id":"toolu_1","name":"get_problem","input":{"problemId":7}},
             {"type":"tool_use","id":"toolu_2","name":"get_problem","input":{"problemId":8}}],
             "usage":{"input_tokens":300,"cache_read_input_tokens":21,"output_tokens":12}}""";
    static final String TEXT = "{\"stop_reason\":\"end_turn\",\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}";

    HttpServer server;
    final AtomicReference<String> requestBody = new AtomicReference<>();
    final AtomicReference<Headers> headers = new AtomicReference<>();
    volatile int status = 200;
    volatile String responseBody = TEXT;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            headers.set(exchange.getRequestHeaders());
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    AnthropicClient client(String effort) {
        return new AnthropicClient(new AssistantProperties.Model("http://127.0.0.1:" + server.getAddress().getPort()
                + "/v1", "claude-x", "test-key-not-real", Duration.ofSeconds(5), 0, 0, effort, 500), JSON);
    }

    JsonNode sent() {
        return JSON.readTree(requestBody.get());
    }

    @Test
    void sendsTheMessagesApiRequestAndReadsToolCallsAndUsage() {
        responseBody = TOOL_TURN;
        Completion c = client("low").complete(List.of(ChatMessage.system("rules"), ChatMessage.user("hi")), TOOLS);

        assertThat(c.content()).isEqualTo("I will look.");
        assertThat(c.toolCalls()).extracting(ToolCall::id).containsExactly("toolu_1", "toolu_2");
        assertThat(JSON.readTree(c.toolCalls().get(0).arguments()).path("problemId").asInt()).isEqualTo(7);
        assertThat(c.inputTokens()).isEqualTo(321);
        assertThat(c.outputTokens()).isEqualTo(12);
        assertThat(headers.get().getFirst("x-api-key")).isEqualTo("test-key-not-real");
        assertThat(headers.get().getFirst("anthropic-version")).isEqualTo("2023-06-01");
        assertThat(headers.get()).doesNotContainKey("Authorization");
        JsonNode sent = sent();
        assertThat(sent.path("system").asString()).isEqualTo("rules");
        assertThat(sent.path("messages")).hasSize(1);
        // the answer's limit plus room for thinking, which counts towards it
        assertThat(sent.path("max_tokens").asInt()).isEqualTo(2500);
        assertThat(sent.path("output_config").path("effort").asString()).isEqualTo("low");
        assertThat(sent.path("tool_choice").path("type").asString()).isEqualTo("auto");
        assertThat(sent.path("tools").path(0).path("input_schema").path("type").asString()).isEqualTo("object");
    }

    @Test
    void returnsTheThinkingUnchangedAndKeepsTheToolsWhenItMustAnswer() {
        responseBody = TOOL_TURN;
        AnthropicClient client = client(null);
        Completion first = client.complete(List.of(ChatMessage.user("hi")), TOOLS);
        JsonNode toolsBefore = sent().path("tools");
        responseBody = TEXT;
        Completion c = client.answer(List.of(ChatMessage.user("hi"),
                ChatMessage.toolCalls(first.content(), first.toolCalls()), ChatMessage.toolResult("toolu_1", "{\"a\":1}"),
                ChatMessage.toolResult("toolu_2", "{\"a\":2}"), ChatMessage.user("answer now")), TOOLS);

        assertThat(c.content()).isEqualTo("ok");
        JsonNode sent = sent();
        assertThat(sent.path("tools")).isEqualTo(toolsBefore);
        assertThat(sent.path("tool_choice").path("type").asString()).isEqualTo("none");
        assertThat(sent.has("output_config")).isFalse();
        assertThat(sent.path("messages")).hasSize(3);
        assertThat(sent.path("messages").path(1).path("content")).isEqualTo(JSON.readTree(TOOL_TURN).path("content"));
        JsonNode results = sent.path("messages").path(2).path("content");
        assertThat(results).extracting(b -> b.path("type").asString())
                .containsExactly("tool_result", "tool_result", "text");
        assertThat(results.path(1).path("tool_use_id").asString()).isEqualTo("toolu_2");
    }

    @Test
    void acceptsTheHistoryOfAnotherProvider() {
        client(null).answer(List.of(ChatMessage.user("hi"), ChatMessage.toolCalls(null, List.of(
                new ToolCall("function-call:1", "get_verification_ret:", "not json", "{\"google\":{}}",
                        "https://other.example/v1/chat/completions"))),
                ChatMessage.toolResult("function-call:1", "{}")), TOOLS);

        JsonNode use = sent().path("messages").path(1).path("content").path(0);
        assertThat(use.path("name").asString()).isEqualTo("get_verification_ret_");
        assertThat(use.path("input").isObject()).isTrue();
        assertThat(use.path("id").asString()).isEqualTo("function-call_1").isEqualTo(sent().path("messages").path(2)
                .path("content").path(0).path("tool_use_id").asString());
    }

    @Test
    void classifiesFailuresSoThatTheRouterCanUseTheFallback() {
        status = 429;
        assertFails(LlmException.Kind.RATE_LIMITED, "429");
        status = 529;
        assertFails(LlmException.Kind.SERVER, "529");
        status = 401;
        responseBody = "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"secret\"}}";
        assertFails(LlmException.Kind.CLIENT, "HTTP 401: authentication_error");
        status = 200;
        responseBody = "{\"stop_reason\":\"refusal\",\"stop_details\":{\"category\":\"cyber\"},\"content\":[]}";
        assertFails(LlmException.Kind.INVALID_RESPONSE, "category=cyber");
        responseBody = "{\"stop_reason\":\"max_tokens\",\"content\":[{\"type\":\"thinking\",\"thinking\":\"\"}]}";
        assertFails(LlmException.Kind.INVALID_RESPONSE, "stop_reason=max_tokens");
        // a tool call cut off by the limit is not run
        responseBody = TOOL_TURN.replace("\"stop_reason\":\"tool_use\"", "\"stop_reason\":\"max_tokens\"");
        assertThat(client(null).complete(List.of(ChatMessage.user("q")), TOOLS).toolCalls()).isEmpty();
        responseBody = "{}";
        assertFails(LlmException.Kind.INVALID_RESPONSE, "no content");
        responseBody = "<html>";
        assertFails(LlmException.Kind.INVALID_RESPONSE, "not JSON");
    }

    private void assertFails(LlmException.Kind kind, String message) {
        assertThatThrownBy(() -> client(null).complete(List.of(ChatMessage.user("q")), TOOLS))
                .isInstanceOfSatisfying(LlmException.class, e -> {
                    assertThat(e.kind()).isEqualTo(kind);
                    assertThat(e.getMessage()).contains(message).doesNotContain("secret");
                });
    }
}
