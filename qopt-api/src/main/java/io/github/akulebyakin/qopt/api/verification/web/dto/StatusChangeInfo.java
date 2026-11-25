package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code StatusChange}: a status change of a suggestion; {@code changedBy} masked, null = system. */
@Schema(name = "StatusChange")
public record StatusChangeInfo(
        @Schema(ref = "#/components/schemas/NullableSuggestionStatus") RecommendationStatus oldStatus,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/SuggestionStatus") RecommendationStatus newStatus,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant changedAt,
        @Schema(types = {"string", "null"}, description = "Masked name; null = system") String changedBy,
        @Schema(types = {"string", "null"}) String reason) {
}
