package io.github.akulebyakin.qopt.boot4.it;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.collector.Collector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Boot 4 application with the starter on PostgreSQL: statements reach a stub ingest server with endpoint pattern,
 * request id, code location and success flag, without any marker value, within the flush interval. Needs Docker.
 */
@SpringBootTest(classes = QoptTestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class QoptStarterIT {

    static final Duration FLUSH = Duration.ofSeconds(2);
    /** US1.1 acceptance bound for the first collected statements. */
    static final Duration US1_1_BOUND = Duration.ofSeconds(60);
    static final int STATEMENTS_PER_REQUEST = 5;
    static final String ENDPOINT = "GET /owners/{ownerId}";

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.0");

    static final StubCollectorServer collector = new StubCollectorServer();

    static final ObjectMapper MAPPER = new ObjectMapper();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.application.name", () -> "boot4-test-app");
        registry.add("qopt.enabled", () -> "true");
        registry.add("qopt.token", () -> "test-token");
        registry.add("qopt.collector-url", collector::url);
        registry.add("qopt.app-packages", () -> "io.github.akulebyakin.qopt.boot4.it");
        registry.add("qopt.flush-interval", () -> FLUSH.toMillis() + "ms");
    }

    @AfterAll
    static void stopCollector() {
        collector.stop();
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    DataSource dataSource;

    @Test
    void collectsRequestStatementsWithoutValues(CapturedOutput output) throws Exception {
        assertThat(Collector.isWrapped(dataSource)).isTrue();

        HttpClient http = HttpClient.newHttpClient();
        long requestedAt = System.nanoTime();
        for (int i = 0; i < 2; i++) {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/owners/1")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("\"failedAsExpected\":true");
        }

        List<JsonNode> requestStatements = new ArrayList<>();
        long firstArrival = -1;
        long deadline = requestedAt + US1_1_BOUND.toNanos();
        while (requestStatements.size() < 2 * STATEMENTS_PER_REQUEST && System.nanoTime() < deadline) {
            requestStatements.clear();
            firstArrival = -1;
            for (StubCollectorServer.Received batch : collector.batches) {
                for (JsonNode s : MAPPER.readTree(batch.body()).get("statements")) {
                    if (ENDPOINT.equals(s.get("endpoint").asString(null))) {
                        requestStatements.add(s);
                        if (firstArrival < 0) {
                            firstArrival = batch.receivedAtNanos();
                        }
                    }
                }
            }
            Thread.sleep(50);
        }

        // US1.1: first batch with request statements within 60 s; the measured time is logged, not asserted tightly
        assertThat(firstArrival).isPositive();
        Duration arrival = Duration.ofNanos(firstArrival - requestedAt);
        System.out.println("qopt IT: first request batch arrived after " + arrival.toMillis() + " ms (flush interval "
                + FLUSH.toMillis() + " ms)");
        assertThat(arrival).isLessThanOrEqualTo(US1_1_BOUND);

        // two requests x five statements, grouped by two distinct request ids
        assertThat(requestStatements).hasSize(2 * STATEMENTS_PER_REQUEST);
        Set<String> requestIds = requestStatements.stream().map(s -> s.get("requestId").asString())
                .collect(Collectors.toSet());
        assertThat(requestIds).hasSize(2);
        for (String id : requestIds) {
            assertThat(requestStatements.stream().filter(s -> id.equals(s.get("requestId").asString())))
                    .hasSize(STATEMENTS_PER_REQUEST);
        }
        assertThat(requestStatements).allSatisfy(s -> {
            assertThat(s.get("location").get("className").asString()).isEqualTo(OwnerController.class.getName());
            assertThat(s.get("location").get("methodName").asString()).isEqualTo("owner");
            assertThat(s.get("location").get("lineNumber").asInt()).isPositive();
        });
        assertThat(requestStatements.subList(0, STATEMENTS_PER_REQUEST)).extracting(s -> s.get("success").asBoolean())
                .containsExactly(true, true, true, false, false);
        assertThat(requestStatements.get(2).get("sql").asString())
                .isEqualTo("select id from owners where card_number = ? and note = ?");
        assertThat(requestStatements.get(1).get("params").get(0).get("length").asString()).isEqualTo("UP_TO_32");

        // ADR 0076: each request is reported once with its total time, the database time is a part of it
        List<JsonNode> requests = new ArrayList<>();
        long requestDeadline = System.nanoTime() + US1_1_BOUND.toNanos();
        while (requests.size() < 2 && System.nanoTime() < requestDeadline) {
            requests.clear();
            for (StubCollectorServer.Received batch : collector.batches) {
                JsonNode root = MAPPER.readTree(batch.body());
                assertThat(root.get("source").asText()).isEqualTo("TESTS");
                root.get("requests").forEach(requests::add);
            }
            Thread.sleep(50);
        }
        assertThat(requests).extracting(r -> r.get("requestId").asText())
                .containsExactlyInAnyOrderElementsOf(requestIds);
        assertThat(requests).allSatisfy(r -> {
            assertThat(r.get("endpoint").asText()).isEqualTo(ENDPOINT);
            assertThat(r.get("statements").asInt()).isEqualTo(STATEMENTS_PER_REQUEST);
            assertThat(r.get("databaseNanos").asLong()).isPositive()
                    .isLessThan(r.get("durationNanos").asLong());
        });

        // statements of the start-up runner are outside a request: they get the name of their code (ADR 0086)
        List<JsonNode> outside = new ArrayList<>();
        for (StubCollectorServer.Received batch : collector.batches) {
            JsonNode root = MAPPER.readTree(batch.body());
            assertThat(root.get("appName").asString()).isEqualTo("boot4-test-app");
            assertThat(root.get("protocolVersion").asInt()).isEqualTo(1);
            assertThat(batch.authorization()).isEqualTo("Bearer test-token");
            for (JsonNode s : root.get("statements")) {
                if (!ENDPOINT.equals(s.get("endpoint").asText())) {
                    outside.add(s);
                }
            }
        }
        assertThat(outside).anySatisfy(s -> {
            assertThat(s.get("sql").asString()).startsWith("insert into owners");
            assertThat(s.get("endpoint").asText()).startsWith("OTHER QoptTestApplication.");
            assertThat(s.get("requestId").isNull()).isFalse();
            assertThat(s.get("params")).hasSize(4);
        });

        // US1.4, NFR4: no marker value anywhere in what left the application or in the log output, although the
        // duplicate-key error message of PostgreSQL quotes the e-mail
        // the stub collector's URL is logged at start-up and its random port may contain 4111 (seen: 41117), so it is
        // masked before the checks
        String everything = (collector.batches.stream().map(StubCollectorServer.Received::body)
                .collect(Collectors.joining("\n")) + "\n" + output.getAll()).replace(collector.url(), "<collector url>");
        assertThat(everything).doesNotContain(QoptTestApplication.EMAIL, QoptTestApplication.CARD,
                QoptTestApplication.LONG_TEXT, "secret", "example.org", "confidential");
        // start of the card number; not inside another number, so timestamps such as ...84111 do not match
        assertThat(everything).doesNotContainPattern("(?<![0-9])4111");
    }
}
