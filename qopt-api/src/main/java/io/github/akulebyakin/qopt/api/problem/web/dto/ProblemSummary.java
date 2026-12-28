package io.github.akulebyakin.qopt.api.problem.web.dto;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ProblemSummary} of {@code docs/api/openapi.yaml}: one row of the problem list (SCR-05). */
@Schema(name = "ProblemSummary")
public record ProblemSummary(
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
        @JsonInclude(JsonInclude.Include.NON_NULL) WontFix wontFix) {

    public ProblemSummary {
        activity = List.copyOf(activity);
    }
}
