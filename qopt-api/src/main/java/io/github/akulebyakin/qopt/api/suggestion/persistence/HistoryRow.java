package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;

/**
 * One row of {@code recommendation_status_history} with the masked name of the user (view
 * {@code v_user_account_masked}); {@code changedBy} is null for a change by the system.
 */
public record HistoryRow(Long recommendationId, Long id, RecommendationStatus oldStatus, RecommendationStatus newStatus,
        Instant changedAt, String changedBy, String reason) {
}
