package io.github.akulebyakin.qopt.platform.verification;

/**
 * A verification of the recommendation is already queued or running; the partial unique index
 * {@code verification_run_one_active_uq} rejected the second one (US4.1).
 */
public class VerificationAlreadyActiveException extends RuntimeException {

    public VerificationAlreadyActiveException(long recommendationId, Throwable cause) {
        super("a verification of recommendation " + recommendationId + " is already running or queued", cause);
    }
}
