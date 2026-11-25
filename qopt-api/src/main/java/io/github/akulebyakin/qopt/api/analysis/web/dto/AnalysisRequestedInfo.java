package io.github.akulebyakin.qopt.api.analysis.web.dto;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AnalysisRequested}: the analysis was requested at {@code requestedAt}. */
@Schema(name = "AnalysisRequested")
public record AnalysisRequestedInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long projectId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant requestedAt) {
}
