package io.github.akulebyakin.qopt.api.problem.web.dto;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.Suggestion;
import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Schema {@code ProblemDetail} of {@code docs/api/openapi.yaml} (SCR-06): the fields of {@link ProblemSummary} and the
 * evidence with the suggestions. The contract writes it as {@code allOf} of the summary and the extra fields; the
 * record lists all fields, which is the same schema once the {@code allOf} is resolved.
 */
@Schema(name = "ProblemDetail")
public record ProblemDetail(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/ProblemType")
        ProblemType type,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/ProblemStatus")
        ProblemStatus status,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String summary,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String endpoint,
        @Schema(types = {"string", "null"}, description = "e.g. OwnerController.processFindForm()")
        String placeInCode,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long calls,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"number", "null"}, minimum = "0", maximum = "1")
        Double shareOfTime,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double totalDurationMs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant lastDetectedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long leadProblemId,
        @JsonInclude(JsonInclude.Include.NON_NULL) ProblemMeasure measure,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED),
                schema = @Schema(minimum = "0")) List<Integer> activity,
        @JsonInclude(JsonInclude.Include.NON_NULL) WontFix wontFix,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long projectId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Normalized SQL without values")
        String query,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean isReadQuery,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<String> callPath,
        @JsonInclude(JsonInclude.Include.NON_NULL) NPlusOneEvidence nPlusOne,
        @JsonInclude(JsonInclude.Include.NON_NULL) FullScanEvidence fullScan,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Evidence of a check of the catalog (ADR 0050); empty for N_PLUS_ONE and FULL_SCAN"))
        List<ProblemFact> facts,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<Suggestion> suggestions,
        @Schema(types = {"string", "null"}) String noSuggestionReason,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fixTitle,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED))
        List<RelatedProblem> sameQuery,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<TopQuery> topQueries,
        @JsonInclude(JsonInclude.Include.NON_NULL) TraceComparison trace) {

    public ProblemDetail {
        activity = List.copyOf(activity);
        callPath = List.copyOf(callPath);
        facts = List.copyOf(facts);
        suggestions = List.copyOf(suggestions);
        sameQuery = List.copyOf(sameQuery);
        topQueries = List.copyOf(topQueries);
    }
}
