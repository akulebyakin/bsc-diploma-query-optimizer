package io.github.akulebyakin.qopt.api.assistant.web.dto;

import io.github.akulebyakin.qopt.api.assistant.service.PromptLibrary;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/** Schema {@code SendMessageRequest}: typed {@code text} or a {@code template}, not both. */
@Schema(name = "SendMessageRequest")
public record SendMessageRequest(
        String text,
        @Schema(allowableValues = {"EXPLAIN_FULL_SCAN", "EXPLAIN_N_PLUS_ONE", "EXPLAIN_CHECK",
                "PROBLEM_WHY_SLOW", "PROBLEM_FIX", "PROBLEM_PLACE",
                "EXPLAIN_SUGGESTION", "EXPLAIN_PROBLEM_TYPE", "PROBLEM_TYPE_EXAMPLE", "PROBLEM_TYPE_FIX",
                "INTERPRET_VERIFICATION"})
        PromptLibrary.Template template,
        @Schema(format = "int64", minimum = "1") @Min(1) Long suggestionId,
        @Schema(format = "int64", minimum = "1") @Min(1) Long verificationId,
        @Schema(allowableValues = {"EN", "RU"}) @Pattern(regexp = "EN|RU") String language) {
}
