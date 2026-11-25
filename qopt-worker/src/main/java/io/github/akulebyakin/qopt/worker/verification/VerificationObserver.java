package io.github.akulebyakin.qopt.worker.verification;

import java.time.Duration;
import java.util.Objects;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

/**
 * Told when the worker ended a verification it had claimed: the worker's metrics and the publisher of
 * {@code VerificationCompleted} implement it. Called after the final status was committed; an observer that fails is
 * logged and does not change the job.
 */
public interface VerificationObserver {

    void finished(Finished verification);

    /**
     * A verification that reached a final status.
     *
     * @param verdict  the stored verdict when the status is DONE, otherwise null
     * @param duration from the claim to the final status
     */
    record Finished(long verificationId, long projectId, VerificationStatus status, VerdictCode verdict,
                    Duration duration) {

        public Finished {
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(duration, "duration");
        }
    }
}
