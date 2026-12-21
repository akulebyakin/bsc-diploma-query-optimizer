package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

/**
 * One row of the verification list (SCR-11); {@code requestedBy} is masked. Medians and speed-up come from
 * {@code v_verification_summary} and are null while the verification has no measurements.
 */
public record VerificationListRow(Long id, Long recommendationId, String suggestionTitle, VerificationStatus status,
        VerdictCode verdict, String requestedBy, Instant requestedAt, Instant startedAt, Instant finishedAt,
        Double beforeMedianNs, Double afterMedianNs, Double speedup) {
}
