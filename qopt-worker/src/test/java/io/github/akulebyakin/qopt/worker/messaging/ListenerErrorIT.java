package io.github.akulebyakin.qopt.worker.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.doThrow;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.events.VerificationRequested;
import io.github.akulebyakin.qopt.worker.WorkerApplication;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisService;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.testsupport.KafkaProbe;
import io.github.akulebyakin.qopt.worker.testsupport.TestBatches;
import io.github.akulebyakin.qopt.worker.verification.ReplayRunner;
import io.github.akulebyakin.qopt.worker.verification.VerificationResults;
import io.micrometer.core.instrument.MeterRegistry;

import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * B12 defect on a real broker (Testcontainers Kafka): an {@link Error} while one record is handled must not stop the
 * worker's listener containers. A verification whose replay throws {@link NoClassDefFoundError} (what the worker image
 * without the Testcontainers jars did) ends FAILED and the next verification runs; an automatic analysis that throws
 * {@link StackOverflowError} is counted, its record goes to the dead-letter topic, and the next project's batch is
 * analysed. Needs Docker.
 */
@SpringBootTest(classes = WorkerApplication.class)
@Import(ListenerErrorIT.FailingReplay.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ListenerErrorIT extends AbstractWorkerIT {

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

    /** A replay that throws the error set in {@link #NEXT_ERROR} once, and otherwise returns an IMPROVES result. */
    @TestConfiguration(proxyBeanMethods = false)
    static class FailingReplay {

        static final AtomicReference<Error> NEXT_ERROR = new AtomicReference<>();

        @Bean
        @Primary
        ReplayRunner failingReplayRunner() {
            return (spec, file, progress) -> {
                Error error = NEXT_ERROR.getAndSet(null);
                if (error != null) {
                    throw error;
                }
                return VerificationResults.improves();
            };
        }
    }

    @MockitoSpyBean
    AnalysisService analysisService;

    @Autowired
    KafkaListenerEndpointRegistry listenerContainers;

    @Autowired
    MeterRegistry meters;

    private final KafkaProbe kafka = new KafkaProbe(KAFKA.getBootstrapServers());

    private void send(String topic, long projectId, Object event) {
        kafka.send(topic, String.valueOf(projectId), json.writeValueAsString(event));
    }

    private long queuedVerification(long project) {
        fixtures.batch(project, TestBatches.twoStatements());
        long recommendation = fixtures.recommendation(project, TestBatches.OWNERS_SQL, "CREATE_INDEX",
                "CREATE INDEX i ON owners (last_name text_pattern_ops)");
        return fixtures.queueVerification(project, recommendation, fixtures.snapshot(project, "shop.dump"));
    }

    private double listenerErrors(String listener) {
        return meters.get(WorkerListeners.ERRORS).tag("listener", listener).counter().count();
    }

    private void assertAllListenersRun() {
        for (String id : WorkerListeners.IDS) {
            assertThat(listenerContainers.getListenerContainer(id)).as(id)
                    .satisfies(c -> assertThat(c.isRunning()).as(id + " running").isTrue());
        }
    }

    @Test
    void verificationWithAnErrorEndsFailedAndTheNextVerificationRuns() {
        long first = fixtures.project("shop");
        long second = fixtures.project("store");
        long failing = queuedVerification(first);
        long next = queuedVerification(second);
        FailingReplay.NEXT_ERROR.set(new NoClassDefFoundError("org/testcontainers/postgresql/PostgreSQLContainer"));

        send(Topics.VERIFICATION_REQUESTED, first, VerificationRequested.of(Instant.now(), first, failing));
        send(Topics.VERIFICATION_REQUESTED, second, VerificationRequested.of(Instant.now(), second, next));

        await().atMost(Duration.ofSeconds(60)).until(() -> fixtures.status(next), "DONE"::equals);
        assertThat(fixtures.status(failing)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT failure_reason FROM verification_run WHERE id = ?", String.class,
                failing)).isEqualTo("NoClassDefFoundError: org/testcontainers/postgresql/PostgreSQLContainer");
        assertAllListenersRun();
    }

    @Test
    void analysisWithAnErrorIsCountedAndTheNextBatchIsAnalysed() {
        long bad = fixtures.project("shop");
        long good = fixtures.project("store");
        long badBatch = fixtures.batch(bad, TestBatches.twoStatements());
        long goodBatch = fixtures.batch(good, TestBatches.twoStatements());
        doThrow(new StackOverflowError()).when(analysisService).analyze(bad);
        String dlt = Topics.deadLetter(Topics.INGEST_BATCH_RECEIVED);
        Map<TopicPartition, Long> mark = kafka.mark(dlt);
        double errorsBefore = listenerErrors(WorkerListeners.BATCH_RECEIVED);

        send(Topics.INGEST_BATCH_RECEIVED, bad, IngestBatchReceived.of(Instant.now(), bad, badBatch));
        send(Topics.INGEST_BATCH_RECEIVED, good, IngestBatchReceived.of(Instant.now(), good, goodBatch));

        await().atMost(Duration.ofSeconds(60)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM analysis_run WHERE project_id = ?", Integer.class, good), n -> n == 1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM analysis_run WHERE project_id = ?", Integer.class, bad))
                .isZero();
        assertThat(listenerErrors(WorkerListeners.BATCH_RECEIVED) - errorsBefore).isEqualTo(1);
        // the failed record is kept on the dead-letter topic, unchanged
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(kafka.valuesAfter(dlt, mark, Duration.ofSeconds(1)))
                        .anySatisfy(v -> assertThat(json.readValue(v, IngestBatchReceived.class).projectId())
                                .isEqualTo(bad)));
        assertAllListenersRun();
    }
}
