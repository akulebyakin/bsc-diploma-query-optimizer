package io.github.akulebyakin.qopt.api.problem.web.dto;

import io.github.akulebyakin.qopt.api.suggestion.web.dto.SuggestionSummary;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code TopQuery} of {@code docs/api/openapi.yaml}: one repeated query of a chatty request (ADR 0081). */
@Schema(name = "TopQuery")
public record TopQuery(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") double perRequest,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String query,
        @JsonInclude(JsonInclude.Include.NON_NULL) RelatedProblem problem,
        @JsonInclude(JsonInclude.Include.NON_NULL) SuggestionSummary suggestion) {
}
