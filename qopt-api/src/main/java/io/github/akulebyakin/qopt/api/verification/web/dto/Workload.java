package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code Workload}: recorded executions that a verification can replay, e.g. {@code GET /owners|24h}. */
@Schema(name = "Workload")
public record Workload(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long requests) {
}
