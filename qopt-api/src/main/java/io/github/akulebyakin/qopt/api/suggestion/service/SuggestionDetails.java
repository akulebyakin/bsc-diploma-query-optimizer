package io.github.akulebyakin.qopt.api.suggestion.service;

import java.util.List;

/**
 * A suggestion with its proposed change and its status history.
 *
 * @param change                the change in one line: index DDL, first ORM change or the rewritten query
 * @param diff                  the change as removed ({@code -}) and added ({@code +}) lines
 * @param expectedEffect        stated effect, if the generator stored one (the explanation of a rewrite)
 * @param changesData           the replayed statement is not a read query, so it cannot be verified (I-06)
 * @param runningVerificationId the queued or running verification, null when none
 */
public record SuggestionDetails(SuggestionItem summary, String change, String diff, String expectedEffect,
        boolean changesData, Long runningVerificationId, List<StatusChangeEntry> history) {

    public SuggestionDetails {
        history = List.copyOf(history);
    }
}
