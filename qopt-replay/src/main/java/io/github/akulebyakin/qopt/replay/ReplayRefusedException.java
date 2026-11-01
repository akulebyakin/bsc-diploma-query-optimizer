package io.github.akulebyakin.qopt.replay;

/**
 * Verification cannot be done honestly, for example because a parameter cannot be inferred from the statement (ADR 0005:
 * values are synthesized, never guessed). Thrown before any measurement; the reason is meant for the user.
 */
public class ReplayRefusedException extends RuntimeException {

    public ReplayRefusedException(String reason) {
        super(reason);
    }

    public ReplayRefusedException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
