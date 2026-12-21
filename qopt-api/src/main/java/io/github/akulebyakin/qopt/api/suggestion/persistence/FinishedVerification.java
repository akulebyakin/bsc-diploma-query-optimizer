package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

/**
 * A finished verification of a suggestion with its verdict; {@code ratio} is after / before (ADR 0006), so the
 * speedup is its inverse, as in {@code v_verification_summary}; the medians come from that view (ADR 0062).
 */
public record FinishedVerification(Long recommendationId, Long verificationId, Instant finishedAt, VerdictCode verdict,
        double ratio, Double beforeMedianNs, Double afterMedianNs) {
}
