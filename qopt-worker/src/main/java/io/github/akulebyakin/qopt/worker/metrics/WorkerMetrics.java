package io.github.akulebyakin.qopt.worker.metrics;

import java.time.Duration;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisObserver;
import io.github.akulebyakin.qopt.worker.verification.VerificationObserver;
import io.github.akulebyakin.qopt.worker.verification.VerificationRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The worker's meters (ADR 0023), exported on the management port as
 * <ul>
 *   <li>{@code qopt_analysis_duration_seconds{trigger}}: stored analysis runs, restore of the copy included;</li>
 *   <li>{@code qopt_verification_duration_seconds{status}}: claimed verifications, from claim to final status;</li>
 *   <li>{@code qopt_verification_total{status,verdict}}: verifications that reached a final status; {@code verdict}
 *       is {@code NONE} unless the status is DONE;</li>
 *   <li>{@code qopt_verification_queue_depth}: QUEUED jobs in the database, read at each scrape.</li>
 * </ul>
 */
@Component
class WorkerMetrics implements AnalysisObserver, VerificationObserver {

    static final String NO_VERDICT = "NONE";

    private static final Logger log = LoggerFactory.getLogger(WorkerMetrics.class);

    private final MeterRegistry meters;

    WorkerMetrics(MeterRegistry meters, VerificationRepository verifications) {
        this.meters = meters;
        Gauge.builder("qopt.verification.queue.depth", verifications, WorkerMetrics::queueDepth)
                .description("Verifications waiting in the database queue (status QUEUED)")
                .strongReference(true)
                .register(meters);
    }

    private static double queueDepth(VerificationRepository verifications) {
        try {
            return verifications.queueDepth();
        } catch (RuntimeException e) {
            log.debug("Queue depth not available: {}", e.getMessage());
            return Double.NaN;
        }
    }

    @Override
    public void finished(AnalysisObserver.Finished analysis) {
        timer("qopt.analysis.duration", "Duration of analysis runs, restore of the copy included",
                "trigger", analysis.trigger().name()).record(analysis.duration());
    }

    @Override
    public void finished(VerificationObserver.Finished verification) {
        String status = verification.status().name();
        timer("qopt.verification.duration", "Duration of verifications from claim to final status",
                "status", status).record(verification.duration());
        Counter.builder("qopt.verification")
                .description("Verifications that reached a final status")
                .tag("status", status)
                .tag("verdict", verification.verdict() == null ? NO_VERDICT : verification.verdict().name())
                .register(meters)
                .increment();
    }

    private Timer timer(String name, String description, String tagKey, String tagValue) {
        return Timer.builder(name).description(description).tag(tagKey, tagValue)
                .maximumExpectedValue(Duration.ofHours(1))
                .register(meters);
    }
}
