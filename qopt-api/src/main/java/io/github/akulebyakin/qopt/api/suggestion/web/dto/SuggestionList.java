package io.github.akulebyakin.qopt.api.suggestion.web.dto;

import java.util.List;

import io.github.akulebyakin.qopt.api.PageInfo;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code SuggestionList} of {@code docs/api/openapi.yaml}: a page of suggestions. */
@Schema(name = "SuggestionList")
public record SuggestionList(
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<SuggestionSummary> items,
        PageInfo page) {

    public SuggestionList {
        items = List.copyOf(items);
    }
}
