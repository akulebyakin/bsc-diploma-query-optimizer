package io.github.akulebyakin.qopt.worker.metrics;

import java.time.Duration;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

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
 * Every series the worker can produce is registered at start-up with value 0 (B14), so a dashboard or an alert that
 * uses {@code rate()} or {@code increase()} sees the first event as an increase and not as a new series. The timers
 * publish percentile histograms through {@code management.metrics.distribution.percentiles-histogram} in
 * {@code qopt-worker.yml}.
 */
@Component
class WorkerMetrics implements AnalysisObserver, VerificationObserver {

    static final String NO_VERDICT = "NONE";

    static final String ANALYSIS_DURATION = "qopt.analysis.duration";
    static final String VERIFICATION_DURATION = "qopt.verification.duration";
    static final String VERIFICATIONS = "qopt.verification";
    static final String QUEUE_DEPTH = "qopt.verification.queue.depth";

    /** Final statuses that the worker itself writes; CANCELLED is set by the API while a job is still queued. */
    static final List<VerificationStatus> WORKER_STATUSES =
            List.of(VerificationStatus.DONE, VerificationStatus.FAILED, VerificationStatus.REFUSED);

    private static final Logger log = LoggerFactory.getLogger(WorkerMetrics.class);

    private final MeterRegistry meters;

    WorkerMetrics(MeterRegistry meters, VerificationRepository verifications) {
        this.meters = meters;
        Gauge.builder(QUEUE_DEPTH, verifications, WorkerMetrics::queueDepth)
                .description("Verifications waiting in the database queue (status QUEUED)")
                .strongReference(true)
                .register(meters);
        for (AnalysisObserver.Trigger trigger : AnalysisObserver.Trigger.values()) {
            analysisTimer(trigger.name());
        }
        for (VerificationStatus status : WORKER_STATUSES) {
            verificationTimer(status.name());
            if (status == VerificationStatus.DONE) {
                for (VerdictCode verdict : VerdictCode.values()) {
                    verifications(status.name(), verdict.name());
                }
            } else {
                verifications(status.name(), NO_VERDICT);
            }
        }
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
        analysisTimer(analysis.trigger().name()).record(analysis.duration());
    }

    @Override
    public void finished(VerificationObserver.Finished verification) {
        String status = verification.status().name();
        verificationTimer(status).record(verification.duration());
        verifications(status, verification.verdict() == null ? NO_VERDICT : verification.verdict().name())
                .increment();
    }

    private Timer analysisTimer(String trigger) {
        return timer(ANALYSIS_DURATION, "Duration of analysis runs, restore of the copy included", "trigger", trigger);
    }

    private Timer verificationTimer(String status) {
        return timer(VERIFICATION_DURATION, "Duration of verifications from claim to final status", "status", status);
    }

    private Counter verifications(String status, String verdict) {
        return Counter.builder(VERIFICATIONS)
                .description("Verifications that reached a final status")
                .tag("status", status)
                .tag("verdict", verdict)
                .register(meters);
    }

    private Timer timer(String name, String description, String tagKey, String tagValue) {
        return Timer.builder(name).description(description).tag(tagKey, tagValue)
                .maximumExpectedValue(Duration.ofHours(1))
                .register(meters);
    }
}
