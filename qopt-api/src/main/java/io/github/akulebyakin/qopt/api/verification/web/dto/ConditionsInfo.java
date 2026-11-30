package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Property {@code conditions} of {@code VerificationResult}: the conditions of the replay (ADR 0005). */
@Schema(name = "VerificationConditions")
public record ConditionsInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int warmupRuns,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double cpuLimit,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int memoryLimitMb,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double latencyMs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long orderSeed,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long synthesisSeed,
        @Schema(types = {"string", "null"}) String imageDigest,
        @Schema(types = {"integer", "null"}, format = "int64") Long scenarioVersionId) {
}
