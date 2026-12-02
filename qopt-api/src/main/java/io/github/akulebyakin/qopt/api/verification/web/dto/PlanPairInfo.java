package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code PlanPair}: a recorded plan before the change with the one at the same position after (ADR 0043). */
@Schema(name = "PlanPair")
public record PlanPairInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
        @Schema(types = {"string", "null"}) String sqlBefore,
        @Schema(types = {"string", "null"}) String sqlAfter,
        @Schema(types = {"string", "null"}) String before,
        @Schema(types = {"string", "null"}) String after) {
}
