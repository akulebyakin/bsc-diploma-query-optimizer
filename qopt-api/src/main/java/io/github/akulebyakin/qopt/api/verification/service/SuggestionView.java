package io.github.akulebyakin.qopt.api.verification.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

/**
 * The suggestion shown on the result page (SCR-09), with its latest finished verification and status history.
 *
 * @param changesData true when the statement is not a read query; such a suggestion cannot be verified (I-06)
 */
public record SuggestionView(long id, long problemId, String problemTitle, RecommendationKind kind,
        RecommendationStatus status, String title, VerdictCode verdict, Double speedup, Long lastVerificationId,
        Instant lastTestedAt, String change, boolean changesData, Long runningVerificationId,
        List<StatusChangeView> history, List<Long> problemIds, Long mergedIntoId) {

    public SuggestionView {
        history = List.copyOf(history);
        problemIds = List.copyOf(problemIds);
    }
}
