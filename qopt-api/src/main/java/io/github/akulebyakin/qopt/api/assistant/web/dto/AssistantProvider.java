package io.github.akulebyakin.qopt.api.assistant.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AssistantProvider}: a provider the page offers, with its default base URL. */
@Schema(name = "AssistantProvider")
public record AssistantProvider(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                allowableValues = {"OPENAI", "GEMINI", "ANTHROPIC", "OPENROUTER", "CUSTOM"})
        String code,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String baseUrl) {
}
