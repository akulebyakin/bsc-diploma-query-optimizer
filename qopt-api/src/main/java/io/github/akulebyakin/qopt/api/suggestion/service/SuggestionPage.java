package io.github.akulebyakin.qopt.api.suggestion.service;

import java.util.List;

/** One page of the suggestion list. */
public record SuggestionPage(List<SuggestionItem> items, int number, int size, long totalElements, int totalPages) {

    public SuggestionPage {
        items = List.copyOf(items);
    }
}
