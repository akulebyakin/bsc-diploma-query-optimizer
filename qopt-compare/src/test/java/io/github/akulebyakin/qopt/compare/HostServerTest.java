package io.github.akulebyakin.qopt.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HostServerTest {

    private final HttpClient http = HttpClient.newHttpClient();
    private HostServer server;

    @BeforeEach
    void start() throws Exception {
        server = new HostServer(Map.of("t1", "before", "t2", "after"),
                List.of(new Comparison.FakeService("POST", "/mail", 202, "{\"ok\":true}", Duration.ofMillis(50))));
    }

    @AfterEach
    void stop() {
        server.close();
    }

    HttpResponse<String> post(String path, String token, String body) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + path))
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    int send(String token, List<StatementEvent> statements, List<RequestEvent> requests) throws Exception {
        return post(Protocol.INGEST_PATH, token, new ObjectMapper().writeValueAsString(
                new EventBatch(1, "shop", "1", 1, 0, statements, null, requests))).statusCode();
    }

    static StatementEvent sql(String request, String text, Long rows) {
        return new StatementEvent(request, "GET /a", 100, 5, text, List.of(), null, 1, true, rows, null, null);
    }

    @Test
    void addsUpTheRunsOfTheMeasuredWorkOnly() throws Exception {
        assertThat(send("t1", List.of(sql("r1", "select 1", 2L), sql("r9", "select 9", 9L)),
                List.of(new RequestEvent("r0", "GET /a", 50, 1, 1, 1), new RequestEvent("r9", "GET /b", 100, 1, 1, 1))))
                .isEqualTo(202);
        send("t1", List.of(sql("r2", "select 2", 3L)), List.of(new RequestEvent("r1", "GET /a", 100, 1000, 400, 1),
                new RequestEvent("r2", "GET /a", 101, 3000, 600, 1)));

        assertThat(server.awaitRun("before", "GET /a", 1, 100, Duration.ofSeconds(5)))
                .isEqualTo(new RunFigures(1, 2, 4000, 1000, 2, 5L, List.of("select 1", "select 2")));
    }

    /** One collection of garbage in a run of ten starts must not decide the time of the run. */
    @Test
    void repeatedStartsCountWithoutTheirFastestAndSlowestTenth() throws Exception {
        List<RequestEvent> runs = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            runs.add(new RequestEvent("r" + i, "GET /a", 100, i == 0 ? 90_000 : i == 1 ? 100 : 1000, i == 0 ? 80_000 : 50, 0));
        }
        send("t1", List.of(), runs);

        RunFigures figures = server.awaitRun("before", "GET /a", 10, 100, Duration.ofSeconds(5));
        assertThat(figures.durationNanos()).isEqualTo(10_000);
        assertThat(figures.databaseNanos()).isEqualTo(500);
        assertThat(figures.runs()).isEqualTo(10);
        // a job that runs the work several times per start is one piece of work, whose slow part counts
        assertThat(server.awaitRun("before", "GET /a", 5, 100, Duration.ofSeconds(5)).durationNanos())
                .isEqualTo(98_100);
    }

    @Test
    void remembersTheVersionThatTheApplicationNames() throws Exception {
        String batch = new ObjectMapper().writeValueAsString(
                new EventBatch(1, "shop", "1", 1, 0, List.of(), null, List.of(), "1.5.0"));

        assertThat(post(Protocol.INGEST_PATH, "t1", batch).statusCode()).isEqualTo(202);
        server.reset("before");
        assertThat(server.appVersion("before")).isEqualTo("1.5.0");
        assertThat(server.appVersion("after")).isNull();
    }

    @Test
    void keepsTheVersionsApartAndForgetsOnReset() throws Exception {
        send("t1", List.of(), List.of(new RequestEvent("r1", "GET /a", 100, 1000, 0, 0)));

        assertThatThrownBy(() -> server.awaitRun("after", "GET /a", 1, 0, Duration.ofMillis(200)))
                .isInstanceOf(TimeoutException.class).hasMessageContaining("runs seen: none");
        assertThatThrownBy(() -> server.awaitRun("before", "GET /b", 1, 0, Duration.ofMillis(200)))
                .isInstanceOf(TimeoutException.class).hasMessageContaining("ran 0 times instead of 1").hasMessageContaining("runs seen: GET /a");
        server.reset("before");
        assertThatThrownBy(() -> server.awaitRun("before", "GET /a", 1, 0, Duration.ofMillis(200)))
                .isInstanceOf(TimeoutException.class);
    }

    @Test
    void refusesARunWithLostEvents() throws Exception {
        send("t1", List.of(sql("r1", "select 1", 2L)), List.of(new RequestEvent("r1", "GET /a", 100, 1000, 400, 2)));
        assertThatThrownBy(() -> server.awaitRun("before", "GET /a", 1, 0, Duration.ofSeconds(1)))
                .hasMessageContaining("sent only 1 of 2 statements");
    }

    @Test
    void acceptsOnlyItsOwnCollectors() throws Exception {
        assertThat(send("other", List.of(), List.of())).isEqualTo(401);
        assertThat(post(Protocol.INGEST_PATH, "t1", "{").statusCode()).isEqualTo(400);
        assertThat(post(Protocol.MAPPING_PATH, "t1", "{}").statusCode()).isEqualTo(202);
    }

    @Test
    void answersForAServiceWithItsDelayAndKeepsTheCall() throws Exception {
        long start = System.nanoTime();
        HttpResponse<String> answer = post("/before/mail", "", "{\"to\":\"a\"}");

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(50));
        assertThat(answer.statusCode()).isEqualTo(202);
        assertThat(answer.body()).isEqualTo("{\"ok\":true}");
        assertThat(server.calls("before")).containsExactly(new HostServer.Call("POST /mail", "{\"to\":\"a\"}"));
        assertThat(server.calls("after")).isEmpty();
    }

    @Test
    void anUnknownServiceIsNotFoundButItsCallCounts() throws Exception {
        assertThat(post("/after/sms", "", "x").statusCode()).isEqualTo(404);
        assertThat(server.calls("after")).containsExactly(new HostServer.Call("POST /sms", "x"));
        assertThat(post("/nobody/sms", "", "x").statusCode()).isEqualTo(404);
    }
}
