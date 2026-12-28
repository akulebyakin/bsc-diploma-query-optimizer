package io.github.akulebyakin.qopt.api.verification.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

/**
 * A verification with status and progress (SCR-08, ADR 0103). {@code step} is set while it runs and
 * {@link VerificationRules#LAST_STEP} once it is done; {@code secondsLeft} stays null.
 *
 * @param requestedBy   masked name of the requesting user
 * @param queuePosition 1 = next job of the worker; null unless QUEUED
 * @param run           measured run of step 3, 1 to twice {@code repetitions}; null in other steps
 */
public record VerificationView(long id, long suggestionId, String suggestionTitle, long problemId,
        VerificationStatus status, Instant requestedAt, Instant startedAt, Instant finishedAt, String requestedBy,
        int repetitions, Integer queuePosition, Integer step, Integer run, Integer secondsLeft, String failureReason,
        VerdictCode verdict) {
}
