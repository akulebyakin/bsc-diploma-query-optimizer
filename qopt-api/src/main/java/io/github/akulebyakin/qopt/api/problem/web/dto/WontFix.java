package io.github.akulebyakin.qopt.api.problem.web.dto;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code WontFix} of {@code docs/api/openapi.yaml}: why, when and by whom a problem was marked (ADR 0099). */
@Schema(name = "WontFix")
public record WontFix(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant markedAt,
        @Schema(types = {"string", "null"}, description = "Masked name; null = the account was deleted")
        String markedBy) {
}
