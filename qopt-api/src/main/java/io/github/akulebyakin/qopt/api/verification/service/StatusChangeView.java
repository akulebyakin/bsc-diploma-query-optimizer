package io.github.akulebyakin.qopt.api.verification.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;

/** A status change of a suggestion; {@code changedBy} is masked, null = system. */
public record StatusChangeView(RecommendationStatus oldStatus, RecommendationStatus newStatus, Instant changedAt,
        String changedBy, String reason) {
}
