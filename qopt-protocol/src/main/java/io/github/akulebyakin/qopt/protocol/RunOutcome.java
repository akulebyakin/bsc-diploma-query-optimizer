package io.github.akulebyakin.qopt.protocol;

/**
 * How a request or a run of background work ended and what preceded it (ADR 0113). Sent only with
 * {@code qopt.run-outcomes=true}. It names no exception and carries no message.
 *
 * @param failed      true for a response of 500 or above and for a run that ended with an exception
 * @param httpStatus  status of the response; null for background work
 * @param attempt     number of the attempt of a Temporal activity, from 1; null for other work
 * @param waitedNanos time the attempt of a Temporal activity waited in its task queue; null if unknown
 */
public record RunOutcome(boolean failed, Integer httpStatus, Integer attempt, Long waitedNanos) {

    public RunOutcome {
        if (httpStatus != null && (httpStatus < 100 || httpStatus > 999)) {
            throw new IllegalArgumentException("httpStatus must have three digits");
        }
        if (attempt != null && attempt < 1) {
            throw new IllegalArgumentException("attempt must be positive");
        }
        if (waitedNanos != null && waitedNanos < 0) {
            throw new IllegalArgumentException("waitedNanos must not be negative");
        }
    }
}
