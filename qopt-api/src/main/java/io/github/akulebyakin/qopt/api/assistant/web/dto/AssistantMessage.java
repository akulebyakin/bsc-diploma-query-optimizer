package io.github.akulebyakin.qopt.api.assistant.web.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AssistantMessage}: a question of the user or an answer of the assistant. */
@Schema(name = "AssistantMessage")
public record AssistantMessage(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"USER", "ASSISTANT"}) String role,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String text,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"EN", "RU"}) String language,
        @JsonInclude(JsonInclude.Include.NON_NULL) String label,
        @JsonInclude(JsonInclude.Include.NON_NULL) AnswerSources sources,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Schema(allowableValues = {"UP", "DOWN"}) String feedback,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean containsSql,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean changesData,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(allowableValues = {"EXPLAIN_FULL_SCAN", "EXPLAIN_N_PLUS_ONE", "EXPLAIN_CHECK",
                "PROBLEM_WHY_SLOW", "PROBLEM_FIX", "PROBLEM_PLACE",
                "EXPLAIN_SUGGESTION", "EXPLAIN_PROBLEM_TYPE", "PROBLEM_TYPE_EXAMPLE", "PROBLEM_TYPE_FIX",
                "INTERPRET_VERIFICATION"})
        String template) {
}
