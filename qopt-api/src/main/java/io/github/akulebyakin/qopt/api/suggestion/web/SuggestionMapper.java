package io.github.akulebyakin.qopt.api.suggestion.web;

import java.util.List;

import io.github.akulebyakin.qopt.api.PageInfo;
import io.github.akulebyakin.qopt.api.suggestion.service.StatusChangeEntry;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionPage;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.StatusChange;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.Suggestion;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.SuggestionList;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.SuggestionSummary;

/**
 * Maps service records of the suggestion feature to the contract's DTOs (hand-written, ADR 0021). Public because the
 * problem detail embeds suggestions.
 */
public final class SuggestionMapper {

    private SuggestionMapper() {
    }

    public static List<Suggestion> toSuggestions(List<SuggestionDetails> details) {
        return details.stream().map(SuggestionMapper::toSuggestion).toList();
    }

    static Suggestion toSuggestion(SuggestionDetails details) {
        SuggestionItem item = details.summary();
        return new Suggestion(item.id(), item.problemId(), item.problemTitle(), item.kind(), item.status(),
                item.title(), item.verdict(), item.speedup(), item.beforeMedianMs(), item.afterMedianMs(),
                item.lastVerificationId(), item.lastTestedAt(),
                details.change(), details.diff(), details.expectedEffect(), details.changesData(),
                details.runningVerificationId(), details.history().stream().map(SuggestionMapper::toChange).toList(),
                item.problemIds(), item.mergedIntoId());
    }

    static SuggestionList toList(SuggestionPage page) {
        return new SuggestionList(page.items().stream().map(SuggestionMapper::toSummary).toList(),
                new PageInfo(page.number(), page.size(), page.totalElements(), page.totalPages()));
    }

    public static SuggestionSummary toSummary(SuggestionItem item) {
        return new SuggestionSummary(item.id(), item.problemId(), item.problemTitle(), item.kind(), item.status(),
                item.title(), item.verdict(), item.speedup(), item.beforeMedianMs(), item.afterMedianMs(),
                item.lastVerificationId(), item.lastTestedAt(),
                item.problemIds());
    }

    static StatusChange toChange(StatusChangeEntry entry) {
        return new StatusChange(entry.oldStatus(), entry.newStatus(), entry.changedAt(), entry.changedBy(),
                entry.reason());
    }
}
