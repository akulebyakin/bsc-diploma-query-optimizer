package io.github.akulebyakin.qopt.api.suggestion.web.dto;

import io.github.akulebyakin.qopt.api.suggestion.service.Decision;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Schema {@code DecisionRequest} of {@code docs/api/openapi.yaml}. A rejection needs a reason of 10 to 500 characters
 * (V-10, V-11); the lower bound depends on the decision and is checked by the service.
 */
@Schema(name = "DecisionRequest")
public record DecisionRequest(
        @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Decision decision,
        @Size(max = 500) String reason,
        @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/SuggestionStatus")
        RecommendationStatus expectedStatus) {
}
