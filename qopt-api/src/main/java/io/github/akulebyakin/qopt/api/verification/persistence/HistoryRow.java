package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;

/** One status change of a recommendation; {@code changedBy} is masked, null = system. */
public record HistoryRow(RecommendationStatus oldStatus, RecommendationStatus newStatus, Instant changedAt,
        String changedBy, String reason) {
}
