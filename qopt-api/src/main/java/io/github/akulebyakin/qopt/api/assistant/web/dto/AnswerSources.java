package io.github.akulebyakin.qopt.api.assistant.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AnswerSources}: where an answer of the assistant came from. */
@Schema(name = "AnswerSources")
public record AnswerSources(
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<String> tools,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<String> refs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String model,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean fallbackUsed,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long inputTokens,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long outputTokens,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long latencyMs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String traceId) {

    public AnswerSources {
        tools = List.copyOf(tools);
        refs = List.copyOf(refs);
    }
}
