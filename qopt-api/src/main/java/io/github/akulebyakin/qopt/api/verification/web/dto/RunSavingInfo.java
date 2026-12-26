package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code RunSaving}: estimated time one recorded request or background run saves (ADR 0086). */
@Schema(name = "RunSaving")
public record RunSavingInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String endpoint,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"REQUEST", "RUN"}) String unit,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double savedMs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double databaseMs) {
}
