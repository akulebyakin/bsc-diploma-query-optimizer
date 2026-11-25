package io.github.akulebyakin.qopt.api.suggestion.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

/**
 * A suggestion as the lists show it.
 *
 * @param verdict            verdict of the latest finished verification, null when never tested
 * @param speedup            before / after of that verification (inverse of the stored ratio), null when never tested
 * @param lastVerificationId latest verification in any status, null when none
 * @param lastTestedAt       end of the latest finished verification
 */
public record SuggestionItem(long id, long problemId, String problemTitle, RecommendationKind kind,
        RecommendationStatus status, String title, VerdictCode verdict, Double speedup, Long lastVerificationId,
        Instant lastTestedAt) {
}
