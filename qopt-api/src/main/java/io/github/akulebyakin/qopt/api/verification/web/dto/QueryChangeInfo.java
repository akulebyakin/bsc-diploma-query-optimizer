package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code QueryChange}: one query of a replayed request before and after the change (ADR 0108). */
@Schema(name = "QueryChange")
public record QueryChangeInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String sql,
        @Schema(ref = "#/components/schemas/NullableQueryLoad") QueryLoadInfo before,
        @Schema(ref = "#/components/schemas/NullableQueryLoad") QueryLoadInfo after) {
}
