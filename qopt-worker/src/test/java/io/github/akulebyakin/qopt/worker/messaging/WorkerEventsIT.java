package io.github.akulebyakin.qopt.worker.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.events.AnalysisCompleted;
import io.github.akulebyakin.qopt.commons.events.AnalysisRequested;
import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.events.VerificationCompleted;
import io.github.akulebyakin.qopt.commons.events.VerificationRequested;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.github.akulebyakin.qopt.worker.WorkerApplication;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.testsupport.KafkaProbe;
import io.github.akulebyakin.qopt.worker.testsupport.StubReplay;
import io.github.akulebyakin.qopt.worker.testsupport.TestBatches;

import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The worker's Kafka side (ADR 0018) with a stubbed replay ({@link StubReplay}): a duplicate
 * {@code verification.requested} does nothing; {@code ingest.batch-received} starts an automatic analysis at most once
 * per {@code qopt.analysis.min-interval}; {@code analysis.requested} always analyses and is announced; an unreadable
 * record goes to the dead-letter topic; the meters appear on the management port. The sweep is effectively off (one
 * hour). Needs Docker.
 */
@SpringBootTest(classes = WorkerApplication.class, webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@Import(StubReplay.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class WorkerEventsIT extends AbstractWorkerIT {

    static final Path COPIES;

    static {
        try {
            COPIES = Files.createTempDirectory("qopt-copies");
            Files.writeString(COPIES.resolve("shop.dump"), "not read by the stubbed replay");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void worker(DynamicPropertyRegistry registry) {
        registry.add("qopt.snapshots.dir", COPIES::toString);
        registry.add("qopt.verification.worker.enabled", () -> "true");
        registry.add("qopt.verification.worker.poll-interval", () -> "1h");
        registry.add("qopt.worker.kafka.listeners-enabled", () -> "true");
        registry.add("qopt.worker.kafka.retry-interval", () -> "100ms");
        registry.add("qopt.analysis.min-interval", () -> "1h");
    }

    @LocalManagementPort
    int managementPort;

    private final KafkaProbe kafka = new KafkaProbe(KAFKA.getBootstrapServers());

    private void send(String topic, long projectId, Object event) {
        kafka.send(topic, String.valueOf(projectId), json.writeValueAsString(event));
    }

    private <T> List<T> after(String topic, Map<TopicPartition, Long> mark, Class<T> type, Duration wait) {
        return kafka.valuesAfter(topic, mark, wait).stream().map(v -> json.readValue(v, type)).toList();
    }

    private long queuedVerification(long project) {
        fixtures.batch(project, TestBatches.twoStatements());
        long recommendation = fixtures.recommendation(project, TestBatches.OWNERS_SQL, "CREATE_INDEX",
                "CREATE INDEX i ON owners (last_name text_pattern_ops)");
        return fixtures.queueVerification(project, recommendation, fixtures.snapshot(project, "shop.dump"));
    }

    @Test
    void duplicateVerificationEventDoesNothing() {
        long project = fixtures.project("shop");
        long id = queuedVerification(project);
        Map<TopicPartition, Long> mark = kafka.mark(Topics.VERIFICATION_COMPLETED);
        int replaysBefore = StubReplay.CALLS.get();
        VerificationRequested event = VerificationRequested.of(Instant.now(), project, id);

        send(Topics.VERIFICATION_REQUESTED, project, event);
        await().atMost(Duration.ofSeconds(60)).until(() -> fixtures.status(id), "DONE"::equals);
        long measurements = jdbc.queryForObject(
                "SELECT count(*) FROM verification_measurement WHERE verification_run_id = ?", Long.class, id);

        // the same record again (a redelivery) and a second request for the finished job
        send(Topics.VERIFICATION_REQUESTED, project, event);
        send(Topics.VERIFICATION_REQUESTED, project, VerificationRequested.of(Instant.now(), project, id));

        List<VerificationCompleted> completed = after(Topics.VERIFICATION_COMPLETED, mark,
                VerificationCompleted.class, Duration.ofSeconds(5)).stream()
                .filter(e -> e.verificationId() == id).toList();
        assertThat(completed).singleElement().satisfies(e -> {
            assertThat(e.status()).isEqualTo(VerificationStatus.DONE);
            assertThat(e.projectId()).isEqualTo(project);
        });
        assertThat(StubReplay.CALLS.get() - replaysBefore).as("replays started").isEqualTo(1);
        assertThat(fixtures.status(id)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM verification_measurement WHERE verification_run_id = ?",
                Long.class, id)).isEqualTo(measurements);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM verification_verdict WHERE verification_run_id = ?",
                Long.class, id)).isEqualTo(1L);
    }

    @Test
    void automaticAnalysisRunsAtMostOncePerInterval() {
        long project = fixtures.project("shop");
        long batch = fixtures.batch(project, TestBatches.twoStatements());
        Map<TopicPartition, Long> mark = kafka.mark(Topics.ANALYSIS_COMPLETED);

        for (int i = 0; i < 3; i++) {
            send(Topics.INGEST_BATCH_RECEIVED, project, IngestBatchReceived.of(Instant.now(), project, batch));
        }
        await().atMost(Duration.ofSeconds(60)).until(() -> count("analysis_run"), n -> n >= 1);
        // a new batch inside the interval does not start a second run either
        long second = fixtures.batch(project, TestBatches.twoStatements());
        send(Topics.INGEST_BATCH_RECEIVED, project, IngestBatchReceived.of(Instant.now(), project, second));
        List<AnalysisCompleted> announced = after(Topics.ANALYSIS_COMPLETED, mark, AnalysisCompleted.class,
                Duration.ofSeconds(5)).stream().filter(e -> e.projectId() == project).toList();
        assertThat(count("analysis_run")).isEqualTo(1);
        assertThat(announced).singleElement().extracting(AnalysisCompleted::analysisRunId)
                .isEqualTo(jdbc.queryForObject("SELECT id FROM analysis_run", Long.class));

        // once the interval has passed since the last run, the newer batch is analysed
        adminJdbc.update("""
                UPDATE analysis_run SET started_at = started_at - interval '2 hours',
                                        finished_at = finished_at - interval '2 hours'""");
        send(Topics.INGEST_BATCH_RECEIVED, project, IngestBatchReceived.of(Instant.now(), project, second));
        await().atMost(Duration.ofSeconds(60)).until(() -> count("analysis_run"), n -> n == 2);
    }

    @Test
    void requestedAnalysisRunsAndIsAnnounced() {
        long project = fixtures.project("shop");
        fixtures.batch(project, TestBatches.twoStatements());
        Map<TopicPartition, Long> mark = kafka.mark(Topics.ANALYSIS_COMPLETED);

        send(Topics.ANALYSIS_REQUESTED, project, AnalysisRequested.of(Instant.now(), project));
        await().atMost(Duration.ofSeconds(60)).until(() -> count("analysis_run"), n -> n == 1);
        Map<String, Object> run = jdbc.queryForMap("SELECT id, statements, full_scan_status FROM analysis_run");
        assertThat(run).containsEntry("statements", 2L).containsEntry("full_scan_status", "SKIPPED");
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(after(Topics.ANALYSIS_COMPLETED, mark, AnalysisCompleted.class, Duration.ofSeconds(2)))
                        .filteredOn(e -> e.projectId() == project)
                        .singleElement().extracting(AnalysisCompleted::analysisRunId).isEqualTo(run.get("id")));

        // an analysis for a project that no longer exists is skipped without an error
        send(Topics.ANALYSIS_REQUESTED, project + 1000, AnalysisRequested.of(Instant.now(), project + 1000));
    }

    @Test
    void unreadableRecordGoesToTheDeadLetterTopic() {
        String dlt = Topics.deadLetter(Topics.VERIFICATION_REQUESTED);
        Map<TopicPartition, Long> mark = kafka.mark(dlt);

        kafka.send(Topics.VERIFICATION_REQUESTED, "1", "{\"not\": \"an event\"}");

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                assertThat(kafka.valuesAfter(dlt, mark, Duration.ofSeconds(1))).contains("{\"not\": \"an event\"}"));
    }

    @Test
    void metersAreExportedOnTheManagementPort() throws Exception {
        long project = fixtures.project("shop");
        long id = queuedVerification(project);
        send(Topics.VERIFICATION_REQUESTED, project, VerificationRequested.of(Instant.now(), project, id));
        await().atMost(Duration.ofSeconds(60)).until(() -> fixtures.status(id), "DONE"::equals);
        send(Topics.ANALYSIS_REQUESTED, project, AnalysisRequested.of(Instant.now(), project));
        await().atMost(Duration.ofSeconds(60)).until(() -> count("analysis_run"), n -> n == 1);

        HttpClient http = HttpClient.newHttpClient();
        HttpResponse<String> health = http.send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + managementPort + "/actuator/health")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(health.statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            String metrics = http.send(HttpRequest.newBuilder(
                    URI.create("http://localhost:" + managementPort + "/actuator/prometheus")).build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            assertThat(metrics)
                    .contains("qopt_verification_total{status=\"DONE\",verdict=\"IMPROVES\"}")
                    .contains("qopt_verification_duration_seconds_count{status=\"DONE\"}")
                    .contains("qopt_analysis_duration_seconds_count{trigger=\"REQUESTED\"}")
                    .contains("qopt_verification_queue_depth");
        });
    }
}
