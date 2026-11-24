package io.github.akulebyakin.qopt.platform.verification;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.VerificationResult;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The verification job (US4.1, ADR 0005): polls the queue, claims the oldest QUEUED verification (SKIP LOCKED, so
 * several workers never take the same one), runs its replay outside any database transaction and stores the runs and
 * verdict (DONE), or ends it as REFUSED (cannot be replayed) or FAILED (error during the run) with a reason.
 * Switched off with {@code qopt.verification.worker.enabled=false}.
 */
@Component
@ConditionalOnProperty(name = "qopt.verification.worker.enabled", havingValue = "true", matchIfMissing = true)
class VerificationWorker {

    static final int MAX_REASON_LENGTH = 500;

    private static final Logger log = LoggerFactory.getLogger(VerificationWorker.class);

    private final VerificationRepository verifications;
    private final ReplaySpecs specs;
    private final SnapshotService snapshots;
    private final ReplayRunner runner;

    VerificationWorker(VerificationRepository verifications, ReplaySpecs specs, SnapshotService snapshots,
                       ReplayRunner runner) {
        this.verifications = verifications;
        this.specs = specs;
        this.snapshots = snapshots;
        this.runner = runner;
    }

    /** Works through the queue until it is empty. */
    @Scheduled(fixedDelayString = "${qopt.verification.worker.poll-interval:5s}",
            initialDelayString = "${qopt.verification.worker.poll-interval:5s}")
    void poll() {
        while (runOnce()) {
            // next job
        }
    }

    /** Claims and runs one job; false when the queue is empty. */
    boolean runOnce() {
        Optional<VerificationRepository.Claimed> claimed = verifications.claimNext();
        if (claimed.isEmpty()) {
            return false;
        }
        long id = claimed.get().id();
        try {
            ReplaySpec spec = specs.load(id);
            Path folder = snapshots.folder().orElseThrow(() -> new ReplayRefusedException(
                    "no folder for database copies is set on the server (QOPT_SNAPSHOT_DIR)"));
            VerificationResult result = runner.run(spec, folder.resolve(spec.snapshotFile()));
            verifications.storeResult(id, result, null);
            log.info("Verification {} done", id);
        } catch (ReplayRefusedException e) {
            log.info("Verification {} refused: {}", id, e.getMessage());
            end(() -> verifications.refuse(id, shorten(e.getMessage())), id);
        } catch (Exception e) {
            log.warn("Verification {} failed", id, e);
            end(() -> verifications.fail(id, reason(e)), id);
        }
        return true;
    }

    private static void end(Runnable action, long id) {
        try {
            action.run();
        } catch (RuntimeException e) {
            // the job was ended elsewhere (e.g. cancelled); the worker goes on with the queue
            log.warn("Verification {} could not be ended: {}", id, e.getMessage());
        }
    }

    static String reason(Throwable e) {
        Objects.requireNonNull(e);
        String type = e.getClass().getSimpleName();
        return shorten(e.getMessage() == null ? type : type + ": " + e.getMessage());
    }

    private static String shorten(String text) {
        String value = text == null || text.isBlank() ? "no reason given" : text.strip();
        return value.length() <= MAX_REASON_LENGTH ? value : value.substring(0, MAX_REASON_LENGTH - 3) + "...";
    }
}
