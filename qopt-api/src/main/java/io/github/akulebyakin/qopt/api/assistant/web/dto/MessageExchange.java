package io.github.akulebyakin.qopt.api.assistant.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code MessageExchange}: the stored question and the answer to it. */
@Schema(name = "MessageExchange")
public record MessageExchange(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AssistantMessage question,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AssistantMessage answer) {
}
