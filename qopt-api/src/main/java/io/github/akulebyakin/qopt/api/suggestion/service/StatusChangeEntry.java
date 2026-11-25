package io.github.akulebyakin.qopt.api.suggestion.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;

/** One status change of a suggestion; {@code changedBy} is a masked name ("T. L."), null for the system. */
public record StatusChangeEntry(RecommendationStatus oldStatus, RecommendationStatus newStatus, Instant changedAt,
        String changedBy, String reason) {
}
