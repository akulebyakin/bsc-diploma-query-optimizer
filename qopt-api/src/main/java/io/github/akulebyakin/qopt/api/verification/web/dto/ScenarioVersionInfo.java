package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.time.Instant;
import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ScenarioVersion}: a stored version of a suggestion's verification scenario (ADR 0042). */
@Schema(name = "ScenarioVersion")
public record ScenarioVersionInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long suggestionId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int version,
        @Schema(types = {"string", "null"}) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Map<String, Object> document,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String sha256,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
        @Schema(types = {"string", "null"}) String createdBy) {
}
