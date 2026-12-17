package io.github.akulebyakin.qopt.api.assistant.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AssistantModelTestResult}: whether one request to the model was answered. */
@Schema(name = "AssistantModelTestResult")
public record AssistantModelTestResult(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean ok,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String model,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long latencyMs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String error,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String detail) {
}
