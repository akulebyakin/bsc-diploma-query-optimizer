package io.github.akulebyakin.qopt.worker.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import io.github.akulebyakin.qopt.worker.WorkerApplication;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.testsupport.StubReplay;
import io.github.akulebyakin.qopt.worker.testsupport.TestBatches;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Kafka is down (ADR 0018): the worker's broker address points at a closed port, so no event can arrive and no
 * completion can be published. The fallback sweep still finds the QUEUED job once it is older than the minimum age and
 * runs it to DONE; the failed publish only costs a counter increment. Replay stubbed ({@link StubReplay}). Needs
 * Docker for PostgreSQL.
 */
@SpringBootTest(classes = WorkerApplication.class, properties = {
        "spring.kafka.bootstrap-servers=localhost:1",
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.producer.properties.max.block.ms=500"})
@Import(StubReplay.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SweepWithoutKafkaIT extends AbstractWorkerIT {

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
        registry.add("qopt.verification.worker.poll-interval", () -> "500ms");
        registry.add("qopt.verification.worker.min-age", () -> "2s");
        registry.add("qopt.worker.kafka.listeners-enabled", () -> "true");
    }

    @Test
    void sweepRunsAQueuedJobWhileKafkaIsDown() {
        long project = fixtures.project("shop");
        fixtures.batch(project, TestBatches.twoStatements());
        long recommendation = fixtures.recommendation(project, TestBatches.OWNERS_SQL, "CREATE_INDEX",
                "CREATE INDEX i ON owners (last_name text_pattern_ops)");
        long id = fixtures.queueVerification(project, recommendation, fixtures.snapshot(project, "shop.dump"));

        // younger than the minimum age: left to its (lost) event for now
        assertThat(fixtures.status(id)).isEqualTo("QUEUED");
        await().atMost(Duration.ofSeconds(60)).until(() -> fixtures.status(id), "DONE"::equals);
        assertThat(jdbc.queryForObject("SELECT verdict FROM verification_verdict WHERE verification_run_id = ?",
                String.class, id)).isEqualTo("IMPROVES");
    }
}
