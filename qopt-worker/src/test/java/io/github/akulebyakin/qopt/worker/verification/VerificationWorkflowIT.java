package io.github.akulebyakin.qopt.worker.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.events.VerificationCompleted;
import io.github.akulebyakin.qopt.commons.events.VerificationRequested;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.testsupport.KafkaProbe;
import io.github.akulebyakin.qopt.worker.testsupport.TestBatches;

import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The asynchronous verification workflow end to end (issue #119, US4.1, ADR 0018): the API's
 * {@code verification.requested} record for a QUEUED job reaches the worker over Kafka; the worker claims the job,
 * restores the registered database copy into a fresh container, replays the recorded statement before and after the
 * index, stores runs and verdict, and publishes {@code verification.completed}. A suggestion the job cannot replay
 * reaches REFUSED with a reason, and that is announced too. The sweep is effectively off here (one hour), so only the
 * event can start the job. Needs Docker.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class VerificationWorkflowIT extends AbstractWorkerIT {

    static final Path COPIES;

    static {
        try {
            COPIES = Files.createTempDirectory("qopt-copies");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final Set<String> FINAL = Set.of("DONE", "FAILED", "REFUSED");
    private static final Duration TIMEOUT = Duration.ofMinutes(4);
    private static final String INDEX_DDL =
            "CREATE INDEX owners_last_name_pattern_idx ON owners (last_name text_pattern_ops)";

    @DynamicPropertySource
    static void worker(DynamicPropertyRegistry registry) {
        registry.add("qopt.snapshots.dir", COPIES::toString);
        registry.add("qopt.verification.worker.enabled", () -> "true");
        registry.add("qopt.verification.worker.poll-interval", () -> "1h");
        registry.add("qopt.worker.kafka.listeners-enabled", () -> "true");
    }

    @BeforeAll
    static void copyOfTheApplicationDatabase() {
        createDatabase("shop_copy", "/verification/owners-copy.sql");
        customFormatDump("shop_copy", COPIES.resolve("shop.dump"));
    }

    private final KafkaProbe kafka = new KafkaProbe(KAFKA.getBootstrapServers());

    record Setup(long project, long verification) {
    }

    /** A project with the recorded owners statement, a suggestion for it, the registered copy and a QUEUED job. */
    private Setup setUp(String kind, String indexDdl) {
        long project = fixtures.project("shop");
        fixtures.batch(project, TestBatches.twoStatements());
        long recommendation = fixtures.recommendation(project, TestBatches.OWNERS_SQL, kind, indexDdl);
        long snapshot = fixtures.snapshot(project, "shop.dump");
        return new Setup(project, fixtures.queueVerification(project, recommendation, snapshot));
    }

    private void request(Setup s) {
        kafka.send(Topics.VERIFICATION_REQUESTED, String.valueOf(s.project()),
                json.writeValueAsString(VerificationRequested.of(Instant.now(), s.project(), s.verification())));
    }

    private String awaitFinalStatus(long verification) {
        return await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(250))
                .until(() -> fixtures.status(verification), FINAL::contains);
    }

    private List<VerificationCompleted> completions(Map<TopicPartition, Long> mark, long verification) {
        return kafka.valuesAfter(Topics.VERIFICATION_COMPLETED, mark, Duration.ofSeconds(3)).stream()
                .map(v -> json.readValue(v, VerificationCompleted.class))
                .filter(e -> e.verificationId() == verification)
                .toList();
    }

    @Test
    void requestedVerificationReachesDoneWithAVerdictAndIsAnnounced() {
        Setup s = setUp("CREATE_INDEX", INDEX_DDL);
        Map<TopicPartition, Long> mark = kafka.mark(Topics.VERIFICATION_COMPLETED);

        request(s);

        assertThat(awaitFinalStatus(s.verification())).as("final status, reason: %s",
                jdbc.queryForObject("SELECT failure_reason FROM verification_run WHERE id = ?", String.class,
                        s.verification())).isEqualTo("DONE");
        Map<String, Object> run = jdbc.queryForMap("""
                SELECT started_at <= finished_at AS ordered, repetitions, image_digest, memory_limit_mb,
                       evidence IS NOT NULL AS evidence
                FROM verification_run WHERE id = ?""", s.verification());
        assertThat(run).containsEntry("ordered", true).containsEntry("repetitions", 10).containsEntry("evidence", true);
        assertThat((String) run.get("image_digest")).startsWith("sha256:");
        // ADR 0026: the stored scenario is a valid document of qopt-scenario that reruns this replay headless
        String scenarioJson = jdbc.queryForObject("SELECT evidence -> 'scenario' FROM verification_run WHERE id = ?",
                String.class, s.verification());
        io.github.akulebyakin.qopt.scenario.Scenario scenario;
        try {
            scenario = io.github.akulebyakin.qopt.scenario.ScenarioReader.read(scenarioJson);
        } catch (io.github.akulebyakin.qopt.scenario.InvalidScenarioException e) {
            throw new AssertionError(String.join("; ", e.problems()), e);
        }
        assertThat(scenario.kind()).isEqualTo("CREATE_INDEX");
        assertThat(scenario.index().ddl()).isEqualTo(INDEX_DDL);
        assertThat(scenario.snapshotFile()).isEqualTo("shop.dump");
        assertThat(scenario.measurement().measuredRuns()).isEqualTo(10);
        // the container memory of qopt-worker.yml (1 GB on the VM), recorded with the result
        assertThat(run).containsEntry("memory_limit_mb", 1024);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM verification_measurement WHERE verification_run_id = ? AND NOT is_warmup""",
                Long.class, s.verification())).isEqualTo(20L);
        // a prefix LIKE on 20000 rows is faster with a text_pattern_ops index; the verdict comes from qopt-verdict
        String verdict = jdbc.queryForObject(
                "SELECT verdict FROM verification_verdict WHERE verification_run_id = ?", String.class,
                s.verification());
        assertThat(verdict).isIn("IMPROVES", "INCONCLUSIVE", "NEUTRAL", "DEGRADES");
        assertThat(jdbc.queryForObject("SELECT r.status FROM recommendation r JOIN verification_run v"
                + " ON v.recommendation_id = r.id WHERE v.id = ?", String.class, s.verification()))
                .isEqualTo("VERIFIED");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(completions(mark, s.verification())).singleElement().satisfies(e -> {
                    assertThat(e.status()).isEqualTo(VerificationStatus.DONE);
                    assertThat(e.projectId()).isEqualTo(s.project());
                }));
    }

    @Test
    void suggestionTheJobCannotReplayIsRefusedWithAReasonAndAnnounced() {
        Setup s = setUp("N_PLUS_ONE_FIX", null);
        Map<TopicPartition, Long> mark = kafka.mark(Topics.VERIFICATION_COMPLETED);

        request(s);

        assertThat(awaitFinalStatus(s.verification())).isEqualTo("REFUSED");
        assertThat(jdbc.queryForObject("SELECT failure_reason FROM verification_run WHERE id = ?", String.class,
                s.verification())).isNotBlank();
        assertThat(jdbc.queryForObject("SELECT r.status FROM recommendation r JOIN verification_run v"
                + " ON v.recommendation_id = r.id WHERE v.id = ?", String.class, s.verification()))
                .isEqualTo("UNVERIFIED");
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(completions(mark, s.verification())).singleElement()
                        .extracting(VerificationCompleted::status).isEqualTo(VerificationStatus.REFUSED));
    }
}
