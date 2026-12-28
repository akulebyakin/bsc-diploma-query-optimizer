package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code QueryLoad}: how often one replayed request sends a query and the time it takes (ADR 0108). */
@Schema(name = "QueryLoad")
public record QueryLoadInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double runs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ms) {
}
