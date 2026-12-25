package io.github.akulebyakin.qopt.api.assistant.web.dto;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AssistantConversation}: a conversation with its kept messages, oldest first. */
@Schema(name = "AssistantConversation")
public record AssistantConversation(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "uuid") String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long projectId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"integer", "null"}, format = "int64")
        Long problemId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/NullableProblemType")
                ProblemType problemType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant expiresAt,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED))
        List<AssistantMessage> messages) {

    public AssistantConversation {
        messages = List.copyOf(messages);
    }
}
