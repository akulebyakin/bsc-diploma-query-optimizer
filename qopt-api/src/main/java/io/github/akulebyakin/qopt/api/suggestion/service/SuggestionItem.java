package io.github.akulebyakin.qopt.api.suggestion.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

/**
 * A suggestion as the lists show it.
 *
 * @param verdict            verdict of the latest finished verification, null when never tested
 * @param speedup            before / after of that verification (inverse of the stored ratio), null when never tested
 * @param beforeMedianMs     typical time before the change in that verification, ms; null when never tested
 * @param afterMedianMs      typical time after the change in that verification, ms; null when never tested
 * @param lastVerificationId latest verification in any status, null when none
 * @param lastTestedAt       end of the latest finished verification
 * @param problemIds         every problem the suggestion addresses, the primary problem first (ADR 0034)
 * @param mergedIntoId       survivor this duplicate was merged into by V20, null for a current suggestion
 */
public record SuggestionItem(long id, long problemId, String problemTitle, RecommendationKind kind,
        RecommendationStatus status, String title, VerdictCode verdict, Double speedup, Double beforeMedianMs,
        Double afterMedianMs, Long lastVerificationId, Instant lastTestedAt, List<Long> problemIds,
        Long mergedIntoId) {

    public SuggestionItem {
        problemIds = List.copyOf(problemIds);
    }
}
