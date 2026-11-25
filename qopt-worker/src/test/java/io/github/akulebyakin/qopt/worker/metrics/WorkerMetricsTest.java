package io.github.akulebyakin.qopt.worker.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisObserver;
import io.github.akulebyakin.qopt.worker.verification.VerificationObserver;
import io.github.akulebyakin.qopt.worker.verification.VerificationRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;

/** The worker's meters with an in-memory registry. */
class WorkerMetricsTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final VerificationRepository verifications = mock(VerificationRepository.class);
    private final WorkerMetrics metrics = new WorkerMetrics(meters, verifications);

    @Test
    void verificationsAreCountedByStatusAndVerdictAndTimed() {
        metrics.finished(new VerificationObserver.Finished(1, 1, VerificationStatus.DONE, VerdictCode.IMPROVES,
                Duration.ofSeconds(30)));
        metrics.finished(new VerificationObserver.Finished(2, 1, VerificationStatus.FAILED, null,
                Duration.ofSeconds(3)));

        assertThat(meters.get("qopt.verification").tags("status", "DONE", "verdict", "IMPROVES").counter().count())
                .isEqualTo(1);
        assertThat(meters.get("qopt.verification").tags("status", "FAILED", "verdict", WorkerMetrics.NO_VERDICT)
                .counter().count()).isEqualTo(1);
        assertThat(meters.get("qopt.verification.duration").tag("status", "DONE").timer()
                .totalTime(java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(30);
    }

    @Test
    void analysesAreTimedByTrigger() {
        metrics.finished(new AnalysisObserver.Finished(1, 5, AnalysisObserver.Trigger.AUTOMATIC,
                Duration.ofMillis(1500)));
        assertThat(meters.get("qopt.analysis.duration").tag("trigger", "AUTOMATIC").timer().count()).isEqualTo(1);
    }

    @Test
    void queueDepthIsReadFromTheDatabaseAndUnknownWhenItFails() {
        when(verifications.queueDepth()).thenReturn(4L).thenThrow(new IllegalStateException("database down"));
        assertThat(meters.get("qopt.verification.queue.depth").gauge().value()).isEqualTo(4);
        assertThat(meters.get("qopt.verification.queue.depth").gauge().value()).isNaN();
    }

    @Test
    void everySeriesTheWorkerProducesExistsBeforeTheFirstEvent() {
        assertThat(meters.get("qopt.analysis.duration").timers()).hasSize(AnalysisObserver.Trigger.values().length);
        assertThat(meters.get("qopt.verification.duration").timers()).hasSize(WorkerMetrics.WORKER_STATUSES.size());
        // DONE with each of the four verdicts, FAILED and REFUSED without a verdict
        assertThat(meters.get("qopt.verification").counters()).hasSize(VerdictCode.values().length + 2)
                .allSatisfy(counter -> assertThat(counter.count()).isZero());
        assertThat(meters.get("qopt.verification").tags("status", "REFUSED", "verdict", WorkerMetrics.NO_VERDICT)
                .counter()).isNotNull();
    }
}
