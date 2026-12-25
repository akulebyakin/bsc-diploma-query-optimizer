package io.github.akulebyakin.qopt.api.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ChatMessage;
import io.github.akulebyakin.qopt.api.assistant.service.llm.Completion;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmException;
import io.github.akulebyakin.qopt.api.assistant.service.llm.OpenAiCompatibleClient;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolCall;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The provider client against a local HTTP server that answers in the chat-completions format (recorded shapes of
 * the protocol, not of a model's text).
 */
class OpenAiCompatibleClientTest {

    static final JsonMapper JSON = JsonMapper.builder().build();

    HttpServer server;
    final AtomicReference<String> requestBody = new AtomicReference<>();
    final AtomicReference<String> authorization = new AtomicReference<>();
    volatile int status = 200;
    volatile String responseBody;
    volatile long delayMs;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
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

    OpenAiCompatibleClient client(Duration timeout, String effort) {
        return new OpenAiCompatibleClient(new AssistantProperties.Model("http://127.0.0.1:" + server.getAddress()
                .getPort() + "/v1", "model-a", "test-key-not-real", timeout, 0, 0, effort, 500), JSON);
    }

    @Test
    void returnsTheProvidersExtraContentOfAToolCallWithTheNextRequest() {
        responseBody = """
                {"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[
                 {"id":"c1","type":"function","function":{"name":"get_problem","arguments":"{}"},
                  "extra_content":{"google":{"thought_signature":"sig-1"}}}]}}]}""";
        OpenAiCompatibleClient client = client(Duration.ofSeconds(5), null);
        Completion first = client.complete(List.of(ChatMessage.user("hi")), List.of());

        assertThat(JSON.readTree(first.toolCalls().get(0).extraContent()).path("google").path("thought_signature")
                .asString()).isEqualTo("sig-1");

        client.complete(List.of(ChatMessage.user("hi"), ChatMessage.toolCalls(null, first.toolCalls()),
                ChatMessage.toolResult("c1", "{}")), List.of());

        JsonNode sent = JSON.readTree(requestBody.get()).path("messages").path(1).path("tool_calls").path(0);
        assertThat(sent.path("extra_content").path("google").path("thought_signature").asString())
                .isEqualTo("sig-1");
        assertThat(sent.path("function").path("name").asString()).isEqualTo("get_problem");
    }

    @Test
    void doesNotSendTheExtraContentOfAnotherProvider() {
        responseBody = """
                {"choices":[{"message":{"role":"assistant","content":"ok"}}]}""";
        client(Duration.ofSeconds(5), null).complete(List.of(ChatMessage.user("hi"), ChatMessage.toolCalls(null,
                List.of(new ToolCall("c1", "get_problem", "{}", "{\"google\":{\"thought_signature\":\"sig-1\"}}",
                        "https://other.example/v1/chat/completions"))), ChatMessage.toolResult("c1", "{}")), List.of());

        JsonNode sent = JSON.readTree(requestBody.get()).path("messages").path(1).path("tool_calls").path(0);
        assertThat(sent.has("extra_content")).isFalse();
        assertThat(sent.path("id").asString()).isEqualTo("c1");
    }

    @Test
    void sendsAnInvalidToolNameOfAnotherProviderInAFormEveryProviderAccepts() {
        responseBody = """
                {"choices":[{"message":{"role":"assistant","content":"ok"}}]}""";
        // the name Gemini called in production; OpenAI answered the history with HTTP 400
        client(Duration.ofSeconds(5), null).complete(List.of(ChatMessage.user("hi"), ChatMessage.toolCalls(null,
                List.of(new ToolCall("c1", "get_verification_ret:", "{}", "{\"google\":{}}",
                        "https://other.example/v1/chat/completions"))), ChatMessage.toolResult("c1", "{}")), List.of());

        assertThat(JSON.readTree(requestBody.get()).path("messages").path(1).path("tool_calls").path(0)
                .path("function").path("name").asString()).isEqualTo("get_verification_ret_");
    }

    @Test
    void sendsNoExtraContentForAToolCallWithoutOne() {
        responseBody = """
                {"choices":[{"message":{"role":"assistant","content":"ok"}}]}""";
        client(Duration.ofSeconds(5), null).complete(List.of(ChatMessage.user("hi"), ChatMessage.toolCalls(null,
                List.of(new ToolCall("c0", "list_problems", "{}"))), ChatMessage.toolResult("c0", "{}")), List.of());

        assertThat(JSON.readTree(requestBody.get()).path("messages").path(1).path("tool_calls").path(0)
                .has("extra_content")).isFalse();
    }

    @Test
    void sendsMessagesToolsAndSettingsAndReadsToolCallsAndUsage() {
        responseBody = """
                {"model":"model-a-2026","choices":[{"message":{"role":"assistant","content":null,"tool_calls":[
                 {"id":"c1","type":"function","function":{"name":"get_problem","arguments":"{\\"problemId\\":7}"}}]}}],
                 "usage":{"prompt_tokens":321,"completion_tokens":12}}""";
        Completion c = client(Duration.ofSeconds(5), "low").complete(List.of(ChatMessage.system("rules"),
                ChatMessage.user("hi"), ChatMessage.toolCalls(null, List.of(new ToolCall("c0", "list_problems", "{}"))),
                ChatMessage.toolResult("c0", "{\"data\":[]}")), List.of(new ToolSpec("get_problem", "d",
                "{\"type\":\"object\",\"properties\":{}}")));

        assertThat(c.toolCalls()).containsExactly(new ToolCall("c1", "get_problem", "{\"problemId\":7}"));
        assertThat(c.model()).isEqualTo("model-a-2026");
        assertThat(c.inputTokens()).isEqualTo(321);
        assertThat(c.outputTokens()).isEqualTo(12);
        assertThat(authorization.get()).isEqualTo("Bearer test-key-not-real");
        JsonNode sent = JSON.readTree(requestBody.get());
        assertThat(sent.path("model").asString()).isEqualTo("model-a");
        assertThat(sent.path("reasoning_effort").asString()).isEqualTo("low");
        assertThat(sent.path("max_completion_tokens").asInt()).isEqualTo(500);
        assertThat(sent.path("tool_choice").asString()).isEqualTo("auto");
        assertThat(sent.path("tools").path(0).path("function").path("parameters").path("type").asString())
                .isEqualTo("object");
        assertThat(sent.path("messages").path(2).path("tool_calls").path(0).path("function").path("name")
                .asString()).isEqualTo("list_problems");
        assertThat(sent.path("messages").path(3).path("role").asString()).isEqualTo("tool");
        assertThat(sent.path("messages").path(3).path("tool_call_id").asString()).isEqualTo("c0");
    }

    @Test
    void readsATextAnswerAndOmitsToolsAndEffortWhenNotGiven() {
        responseBody = "{\"choices\":[{\"message\":{\"content\":\"Use an index.\"}}]}";
        Completion c = client(Duration.ofSeconds(5), " ").complete(List.of(ChatMessage.user("q")), List.of());
        assertThat(c.content()).isEqualTo("Use an index.");
        assertThat(c.model()).isEqualTo("model-a");
        assertThat(c.inputTokens()).isZero();
        JsonNode sent = JSON.readTree(requestBody.get());
        assertThat(sent.has("tools")).isFalse();
        assertThat(sent.has("reasoning_effort")).isFalse();
    }

    @Test
    void classifiesFailures() {
        responseBody = "{\"error\":{\"type\":\"rate_limit\",\"message\":\"slow down, your prompt was ...\"}}";
        status = 429;
        assertKind(LlmException.Kind.RATE_LIMITED);
        status = 503;
        assertKind(LlmException.Kind.SERVER);
        status = 401;
        assertThatThrownBy(() -> client(Duration.ofSeconds(5), null).complete(List.of(ChatMessage.user("q")),
                List.of())).isInstanceOfSatisfying(LlmException.class, e -> {
                    assertThat(e.kind()).isEqualTo(LlmException.Kind.CLIENT);
                    // the provider's message could echo the prompt; only its type is kept
                    assertThat(e.getMessage()).contains("rate_limit").doesNotContain("prompt");
                });
        status = 200;
        responseBody = "{\"choices\":[]}";
        assertKind(LlmException.Kind.INVALID_RESPONSE);
        responseBody = "{\"choices\":[{\"finish_reason\":\"malformed_function_call\",\"message\":{}}]}";
        assertThatThrownBy(() -> client(Duration.ofSeconds(5), null).complete(List.of(ChatMessage.user("q")),
                List.of())).hasMessageContaining("finish_reason=malformed_function_call");
        responseBody = "<html>";
        assertKind(LlmException.Kind.INVALID_RESPONSE);
    }

    @Test
    void timesOut() {
        responseBody = "{\"choices\":[{\"message\":{\"content\":\"late\"}}]}";
        delayMs = 1500;
        assertThatThrownBy(() -> client(Duration.ofMillis(300), null).complete(List.of(ChatMessage.user("q")),
                List.of())).isInstanceOfSatisfying(LlmException.class,
                        e -> assertThat(e.kind()).isEqualTo(LlmException.Kind.TIMEOUT));
    }

    @Test
    void theKeyIsNeverPrinted() {
        AssistantProperties.Model model = new AssistantProperties.Model("http://x/v1", "m", "sk-secret-value",
                Duration.ofSeconds(1), 0, 0, null, 10);
        assertThat(model.toString()).doesNotContain("sk-secret-value").contains("<set>");
    }

    private void assertKind(LlmException.Kind kind) {
        assertThatThrownBy(() -> client(Duration.ofSeconds(5), null).complete(List.of(ChatMessage.user("q")),
                List.of())).isInstanceOfSatisfying(LlmException.class, e -> assertThat(e.kind()).isEqualTo(kind));
    }
}
