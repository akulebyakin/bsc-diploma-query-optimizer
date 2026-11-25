package io.github.akulebyakin.qopt.api.verification.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

/**
 * A verification with status and progress (SCR-08). The worker records no progress inside a running replay, so
 * {@code step} is {@link VerificationRules#LAST_STEP} for a finished job and null otherwise, and {@code run} and
 * {@code secondsLeft} stay null.
 *
 * @param requestedBy   masked name of the requesting user
 * @param queuePosition 1 = next job of the worker; null unless QUEUED
 */
public record VerificationView(long id, long suggestionId, String suggestionTitle, long problemId,
        VerificationStatus status, Instant requestedAt, Instant startedAt, Instant finishedAt, String requestedBy,
        int repetitions, Integer queuePosition, Integer step, Integer run, Integer secondsLeft, String failureReason,
        VerdictCode verdict) {
}
