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
 * @param restartedAt   latest start of the application after the change, null when none was seen
 * @param mergedPull    the pull request that brought the fix into the code, null when it came another way
 * @param fixedAt       when it was first seen to work live, null before
 * @param lostAt        start of the application since which a fix that worked has no effect, null while it has
 * @param live          the endpoint before and after the change
 * @param now           the endpoint since {@code lostAt}, null while the fix works
 */
public record PlannedFix(long id, long problemId, String problemTitle, String title, SuggestionDetails suggestion,
        String change, FixStep step, String endpoint, String placeInCode,
        Integer line, String statement, String advice, Instant addedAt, Instant codeChangedAt,
        String codeChangedBy, Instant restartedAt, MergedPull mergedPull, Instant fixedAt, Instant lostAt, LiveCheck live,
        LiveCheck.Load now) {

    /** A merged pull request in GitHub. */
    public record MergedPull(int number, String url) {
    }
}
