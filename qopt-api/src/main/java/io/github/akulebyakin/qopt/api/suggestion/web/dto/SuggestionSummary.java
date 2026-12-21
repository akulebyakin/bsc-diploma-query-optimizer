package io.github.akulebyakin.qopt.api.suggestion.web.dto;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code SuggestionSummary} of {@code docs/api/openapi.yaml}: one row of the suggestion list (SCR-10). */
@Schema(name = "SuggestionSummary")
public record SuggestionSummary(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long problemId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String problemTitle,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/SuggestionKind")
        RecommendationKind kind,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/SuggestionStatus")
        RecommendationStatus status,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
        @Schema(ref = "#/components/schemas/NullableVerdict") VerdictCode verdict,
        @Schema(types = {"number", "null"}) Double speedup,
        @Schema(types = {"number", "null"}) Double beforeMedianMs,
        @Schema(types = {"number", "null"}) Double afterMedianMs,
        @Schema(types = {"integer", "null"}, format = "int64") Long lastVerificationId,
        @Schema(types = {"string", "null"}, format = "date-time") Instant lastTestedAt,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Every problem the suggestion addresses, the primary problem (problemId) first"),
                schema = @Schema(format = "int64")) List<Long> problemIds) {

    public SuggestionSummary {
        problemIds = List.copyOf(problemIds);
    }
}
