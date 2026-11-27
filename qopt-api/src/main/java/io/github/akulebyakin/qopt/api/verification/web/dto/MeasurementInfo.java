package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code Measurement}: one measured run (warm-up runs are not listed). */
@Schema(name = "Measurement")
public record MeasurementInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int sequenceNo,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"BEFORE", "AFTER"}) String variant,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double durationMs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int statementCount) {
}
