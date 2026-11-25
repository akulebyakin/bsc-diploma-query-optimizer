package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code VariantStats}: median, 95th percentile and statements per request of one variant. */
@Schema(name = "VariantStats")
public record VariantStatsInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double medianMs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double p95Ms,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double queriesPerRequest) {
}
