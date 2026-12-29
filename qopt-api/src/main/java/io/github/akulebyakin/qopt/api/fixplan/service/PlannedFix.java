package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;

/**
 * One fix of the plan: a suggestion, or the advice of a problem that has none.
 *
 * @param title         what to do: the title of the suggestion, or the advice in a few words
 * @param suggestion    null when the problem has only advice
 * @param change        the change in one line
 * @param placeInCode   class and method of its primary problem, null when unknown
 * @param line          line in that class, null when unknown
 * @param statement     normalized SQL of its primary problem
 * @param advice        how to fix it, from the check that found the problem; null for N+1 and full scan
 * @param codeChangedAt when the code was changed, null before
 * @param codeChangedBy masked name of who changed the code or started the pull request, null when unknown
 * @param restartedAt   first start of the application after the change, null when none was seen
 * @param mergedPull    the pull request that brought the fix into the code, null when it came another way
 * @param fixedAt       when it was first seen to work live, null before
 * @param live          the endpoint before and after the change
 */
public record PlannedFix(long id, long problemId, String problemTitle, String title, SuggestionDetails suggestion,
        String change, FixStep step, String endpoint, String placeInCode,
        Integer line, String statement, String advice, Instant addedAt, Instant codeChangedAt,
        String codeChangedBy, Instant restartedAt, MergedPull mergedPull, Instant fixedAt, LiveCheck live) {

    /** A merged pull request in GitHub. */
    public record MergedPull(int number, String url) {
    }
}
