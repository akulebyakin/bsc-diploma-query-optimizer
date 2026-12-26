package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;

/**
 * One fix of the plan.
 *
 * @param placeInCode   class and method of its primary problem, null when unknown
 * @param line          line in that class, null when unknown
 * @param statement     normalized SQL of its primary problem
 * @param codeChangedAt when the code was changed, null before
 * @param live          the endpoint before and after the change
 */
public record PlannedFix(SuggestionDetails suggestion, FixStep step, String endpoint, String placeInCode,
        Integer line, String statement, Instant addedAt, Instant codeChangedAt, LiveCheck live) {

    public long id() {
        return suggestion.summary().id();
    }
}
