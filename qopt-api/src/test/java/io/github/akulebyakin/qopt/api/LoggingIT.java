package io.github.akulebyakin.qopt.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.commons.observability.TraceReferences;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Structured logging (ADR 0023, B6 acceptance): every console line is ECS JSON, and the lines written while a request
 * runs carry the same trace ID as the {@code X-Trace-Id} response header. The dispatcher's debug log is switched on
 * here only to have a line inside the request.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0", "logging.level.org.springframework.web.servlet.DispatcherServlet=DEBUG"})
@AutoConfigureTracing
@ExtendWith(OutputCaptureExtension.class)
class LoggingIT {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", ApiDatabase::jdbcUrl);
        registry.add("spring.datasource.username", () -> ApiDatabase.API_USER);
        registry.add("spring.datasource.password", () -> ApiDatabase.API_PASSWORD);
    }

    @Test
    void requestLogLinesAreEcsJsonWithTheTraceIdOfTheResponse(CapturedOutput output) throws Exception {
        String traceId = getRoles().headers().firstValue(TraceReferences.TRACE_ID_HEADER).orElseThrow();
        assertThat(traceId).matches("[0-9a-f]{32}");

        List<String> lines = output.getOut().lines().filter(line -> line.startsWith("{")).toList();
        assertThat(lines).isNotEmpty();
        List<JsonNode> requestLines = lines.stream().map(JSON::readTree)
                .filter(node -> node.toString().contains("/api/v1/roles")).toList();
        assertThat(requestLines).as("log lines of the request").isNotEmpty();
        for (JsonNode line : requestLines) {
            assertThat(line.has("@timestamp")).isTrue();
            assertThat(line.path("ecs").path("version").asString()).isNotBlank();
            assertThat(line.path("service").path("name").asString()).isEqualTo("qopt-api");
            assertThat(line.path("traceId").asString()).isEqualTo(traceId);
            assertThat(line.path("spanId").asString()).matches("[0-9a-f]{16}");
        }
    }

    private HttpResponse<String> getRoles() throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/roles")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void consoleLinesAreJsonOnly(CapturedOutput output) throws Exception {
        getRoles();

        assertThat(output.getOut().lines().filter(line -> !line.isBlank()))
                .allSatisfy(line -> assertThat(JSON.readTree(line).isObject()).isTrue());
    }
}
