package io.github.akulebyakin.qopt.worker.verification;

import java.time.Duration;
import java.util.function.LongSupplier;

import io.github.akulebyakin.qopt.replay.ReplayProgress;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stores the progress of one job for the progress page (SCR-08, ADR 0103): every new step at once, the current run at
 * most once per {@link #INTERVAL}. A failed write is logged and never stops the replay.
 */
final class StoredProgress implements ReplayProgress {

    static final Duration INTERVAL = Duration.ofSeconds(1);

    private static final Logger log = LoggerFactory.getLogger(StoredProgress.class);
    private static final int PREPARING = 2;
    private static final int MEASURING = 3;
    private static final int JUDGING = 4;

    private final VerificationRepository verifications;
    private final long verificationId;
    private final LongSupplier nanoTime;
    private long lastRunStoredAt;

    StoredProgress(VerificationRepository verifications, long verificationId, LongSupplier nanoTime) {
        this.verifications = verifications;
        this.verificationId = verificationId;
        this.nanoTime = nanoTime;
    }

    @Override
    public void preparing() {
        store(PREPARING, null);
    }

    @Override
    public void measuring(int run) {
        long now = nanoTime.getAsLong();
        if (run == 1 || now - lastRunStoredAt >= INTERVAL.toNanos()) {
            lastRunStoredAt = now;
            store(MEASURING, run);
        }
    }

    @Override
    public void judging() {
        store(JUDGING, null);
    }

    private void store(int step, Integer run) {
        try {
            verifications.storeProgress(verificationId, step, run);
        } catch (RuntimeException e) {
            log.warn("Progress of verification {} not stored: {}", verificationId, e.getMessage());
        }
    }
}
