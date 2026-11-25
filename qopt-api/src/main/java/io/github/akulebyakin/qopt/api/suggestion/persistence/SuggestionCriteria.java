package io.github.akulebyakin.qopt.api.suggestion.persistence;

import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

/**
 * Filters and page of the suggestion list (operation {@code listSuggestions}); null filters mean "all".
 *
 * @param verdict verdict of the latest finished verification
 */
public record SuggestionCriteria(long projectId, RecommendationStatus status, RecommendationKind kind,
        VerdictCode verdict, int page, int size) {
}
