package io.github.akulebyakin.qopt.api.assistant.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Operation {@code getAssistant}: the assistant is on, with these settings. */
@Schema(name = "AssistantInfo")
public record AssistantInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String model,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"})
        String fallbackModel,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int maxMessageLength,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int historyMessages,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long historyTtlHours,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String promptVersion) {
}
