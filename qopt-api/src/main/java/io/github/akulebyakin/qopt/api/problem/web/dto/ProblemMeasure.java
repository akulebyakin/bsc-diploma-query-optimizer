package io.github.akulebyakin.qopt.api.problem.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ProblemMeasure} of {@code docs/api/openapi.yaml}: how large a problem is (ADR 0081). */
@Schema(name = "ProblemMeasure")
public record ProblemMeasure(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") double value,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"QUERIES", "TIMES", "ROWS"})
        String unit) {
}
