package io.github.akulebyakin.qopt.api.assistant.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;

/** Schema {@code CreateConversationRequest}. */
@Schema(name = "CreateConversationRequest")
public record CreateConversationRequest(
        @Schema(types = {"integer", "null"}, format = "int64", minimum = "1") @Min(1) Long problemId) {
}
