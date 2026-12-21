package io.github.akulebyakin.qopt.api.problem.web.dto;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code TraceMeasure} of {@code docs/api/openapi.yaml}: the problem's endpoint in one analysis (ADR 0065). */
@Schema(name = "TraceMeasure")
public record TraceMeasure(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long analysisRunId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant measuredAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long requests,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double executionsPerRequest,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double statementsPerRequest,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int maxBatchSize) {
}
