package io.github.akulebyakin.qopt.api.suggestion.service;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;

/**
 * A tech lead's decision on a suggestion (SCR-09) and the status it leads to from the current one. The allowed
 * transitions are not repeated here: the database refuses the others (table {@code recommendation_status_transition},
 * trigger {@code recommendation_status_check}).
 */
public enum Decision {
    ACCEPT,
    REJECT,
    /** Undo a decision: an accepted suggestion is tested again ({@code VERIFIED}), a rejected one not tested. */
    REOPEN;

    /** Status after this decision when the suggestion is now in {@code current}. */
    public RecommendationStatus target(RecommendationStatus current) {
        return switch (this) {
            case ACCEPT -> RecommendationStatus.ACCEPTED;
            case REJECT -> RecommendationStatus.REJECTED;
            case REOPEN -> current == RecommendationStatus.ACCEPTED ? RecommendationStatus.VERIFIED
                    : RecommendationStatus.UNVERIFIED;
        };
    }
}
