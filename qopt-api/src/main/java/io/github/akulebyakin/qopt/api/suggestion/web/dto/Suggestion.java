package io.github.akulebyakin.qopt.api.suggestion.web.dto;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Schema {@code Suggestion} of {@code docs/api/openapi.yaml}: the fields of {@link SuggestionSummary} with the change
 * and the history. The contract writes it as {@code allOf}; the record lists all fields, which is the same schema once
 * the {@code allOf} is resolved.
 */
@Schema(name = "Suggestion")
public record Suggestion(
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
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Short change, e.g. @BatchSize(size = 20) on Pet.visits") String change,
        @Schema(types = {"string", "null"}) String diff,
        @Schema(types = {"string", "null"}) String expectedEffect,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "True = not a read query; Verify disabled (I-06)") boolean changesData,
        @Schema(types = {"integer", "null"}, format = "int64") Long runningVerificationId,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<StatusChange> history,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Every problem the suggestion addresses, the primary problem (problemId) first"),
                schema = @Schema(format = "int64")) List<Long> problemIds,
        @Schema(types = {"integer", "null"}, format = "int64",
                description = "Suggestion this duplicate was merged into; null for a current suggestion")
        Long mergedIntoId) {

    public Suggestion {
        history = List.copyOf(history);
        problemIds = List.copyOf(problemIds);
    }
}
