package io.github.akulebyakin.qopt.api.suggestion.web.dto;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code StatusChange} of {@code docs/api/openapi.yaml}: one row of a suggestion's status history. */
@Schema(name = "StatusChange")
public record StatusChange(
        @Schema(ref = "#/components/schemas/NullableSuggestionStatus") RecommendationStatus oldStatus,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/SuggestionStatus")
        RecommendationStatus newStatus,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant changedAt,
        @Schema(types = {"string", "null"}, description = "Masked name; null = system") String changedBy,
        @Schema(types = {"string", "null"}) String reason) {
}
