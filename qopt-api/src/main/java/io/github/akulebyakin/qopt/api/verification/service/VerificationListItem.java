package io.github.akulebyakin.qopt.api.verification.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

/**
 * A row of the verification list (SCR-11); {@code durationSeconds} is null until the job finished. The typical
 * durations and the speed-up are set only once the verification has a verdict (ADR 0062).
 */
public record VerificationListItem(long id, long suggestionId, String suggestionTitle, VerificationStatus status,
        VerdictCode verdict, String requestedBy, Instant requestedAt, Long durationSeconds, Double beforeMedianMs,
        Double afterMedianMs, Double speedup) {
}
