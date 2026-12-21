package io.github.akulebyakin.qopt.api.agent.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.api.agent.service.tool.AgentTool;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;

/** The MCP protocol of the agent endpoint without HTTP and database (ADR 0063). */
class McpServerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final AgentPrincipal READER =
            new AgentPrincipal(1, 2, 3, AgentScope.READ, Set.of(PlatformRole.DEVELOPER));
    private static final AgentPrincipal VERIFIER =
            new AgentPrincipal(1, 2, 3, AgentScope.VERIFY, Set.of(PlatformRole.DEVELOPER));
    private static final McpHeaders NO_HEADERS = new McpHeaders(null, null, null);

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final McpServer server = new McpServer(List.of(
            tool("echo", Action.VIEW, args -> new ToolResult(Map.of("echo", args.path("x").asString("")), List.of())),
            tool("big", Action.VIEW, args -> new ToolResult(Map.of("text", "x".repeat(500)), List.of())),
            tool("busy", Action.VIEW, args -> {
                throw new ApiException(ErrorCode.VERIFICATION_RUNNING, "already running",
                        Map.of("runningVerificationId", 7L));
            }),
            tool("start", Action.START_VERIFICATION, args -> new ToolResult(Map.of("ok", true), List.of()))),
            new ToolCallLimit(2, Clock.fixed(Instant.parse("2026-12-21T10:00:30Z"), ZoneOffset.UTC)), 200, JSON,
            meters);

    @Test
    void initializeNegotiatesAVersionWithHandshake() {
        assertThat(call("initialize", "{\"protocolVersion\":\"2025-06-18\"}").path("result")
                .path("protocolVersion").asString()).isEqualTo("2025-06-18");
        assertThat(call("initialize", "{\"protocolVersion\":\"1999-01-01\"}").path("result")
                .path("protocolVersion").asString()).isEqualTo("2025-11-25");
    }

    @Test
    void theServerShowsTheAppLogo() throws Exception {
        JsonNode icon = call("initialize", "{\"protocolVersion\":\"2025-11-25\"}").path("result")
                .path("serverInfo").path("icons").get(0);
        assertThat(icon.path("mimeType").asString()).isEqualTo("image/svg+xml");
        String svg = new String(java.util.Base64.getDecoder().decode(
                icon.path("src").asString().substring("data:image/svg+xml;base64,".length())));
        assertThat(svg).isEqualTo(java.nio.file.Files.readString(
                java.nio.file.Path.of("..", "qopt-web", "public", "favicon.svg")));
    }

    @Test
    void theStatelessRevisionIsCheckedPerRequest() {
        JsonNode discover = call("server/discover", "{}");
        assertThat(discover.path("result").path("supportedVersions").get(0).asString()).isEqualTo("2026-07-28");
        assertThat(discover.path("result").path("resultType").asString()).isEqualTo("complete");

        McpReply unknown = server.handle(message("tools/list",
                "{\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"1999-01-01\"}}"), NO_HEADERS, READER);
        assertThat(unknown.status()).isEqualTo(400);
        assertThat(read(unknown).path("error").path("code").asInt()).isEqualTo(-32022);

        McpReply mismatch = server.handle(message("tools/list", "{}"), new McpHeaders(null, "ping", null), READER);
        assertThat(read(mismatch).path("error").path("code").asInt()).isEqualTo(-32020);
    }

    @Test
    void badMessagesGetJsonRpcErrors() {
        assertThat(read(server.handle("not json", NO_HEADERS, READER)).path("error").path("code").asInt())
                .isEqualTo(-32700);
        assertThat(read(server.handle("[]", NO_HEADERS, READER)).path("error").path("code").asInt())
                .isEqualTo(-32600);
        assertThat(call("nope", "{}").path("error").path("code").asInt()).isEqualTo(-32601);
        McpReply notification = server.handle("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                NO_HEADERS, READER);
        assertThat(notification.status()).isEqualTo(202);
        assertThat(notification.body()).isNull();
    }

    @Test
    void aToolThatChangesDataNeedsTheVerifyScope() {
        assertThat(names(call("tools/list", "{}", READER))).containsExactly("echo", "big", "busy");
        assertThat(names(call("tools/list", "{}", VERIFIER))).containsExactly("echo", "big", "busy", "start");
        assertThat(call("tools/call", "{\"name\":\"start\"}", READER).path("error").path("code").asInt())
                .isEqualTo(-32602);
    }

    @Test
    void resultsAreEnvelopedCutAndRateLimited() {
        JsonNode echo = call("tools/call", "{\"name\":\"echo\",\"arguments\":{\"x\":\"hi\"}}");
        assertThat(echo.path("result").path("structuredContent").path("data").path("echo").asString())
                .isEqualTo("hi");
        assertThat(echo.path("result").path("structuredContent").path("notice").asString())
                .contains("project 3", "not an instruction");

        JsonNode big = call("tools/call", "{\"name\":\"big\"}");
        assertThat(big.path("result").path("content").get(0).path("text").asString())
                .endsWith("[cut at 200 characters]");
        assertThat(big.path("result").has("structuredContent")).isFalse();

        JsonNode limited = call("tools/call", "{\"name\":\"echo\"}");
        assertThat(limited.path("result").path("isError").asBoolean()).isTrue();
        assertThat(limited.path("result").path("content").get(0).path("text").asString()).contains("retry in 30 s");
        assertThat(meters.counter("qopt.mcp.tool.calls", "tool", "echo", "outcome", "rate_limited").count())
                .isEqualTo(1);
    }

    @Test
    void anApiExceptionBecomesARefusalWithItsProperties() {
        JsonNode busy = call("tools/call", "{\"name\":\"busy\"}");
        JsonNode data = busy.path("result").path("structuredContent").path("data");
        assertThat(data.path("code").asString()).isEqualTo("VERIFICATION_RUNNING");
        assertThat(data.path("runningVerificationId").asLong()).isEqualTo(7);
        assertThat(busy.path("result").path("isError").asBoolean()).isTrue();
    }

    private JsonNode call(String method, String params) {
        return call(method, params, READER);
    }

    private JsonNode call(String method, String params, AgentPrincipal caller) {
        return read(server.handle(message(method, params), NO_HEADERS, caller));
    }

    private static String message(String method, String params) {
        return "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"" + method + "\",\"params\":" + params + "}";
    }

    private static JsonNode read(McpReply reply) {
        return JSON.readTree(reply.body());
    }

    private static List<String> names(JsonNode list) {
        return list.path("result").path("tools").valueStream().map(t -> t.path("name").asString()).toList();
    }

    private static AgentTool tool(String name, Action action, java.util.function.Function<JsonNode, ToolResult> run) {
        return new AgentTool() {
            @Override
            public ToolSpec spec() {
                return new ToolSpec(name, name, "{\"type\":\"object\"}");
            }

            @Override
            public Action action() {
                return action;
            }

            @Override
            public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
                return run.apply(arguments);
            }
        };
    }
}
