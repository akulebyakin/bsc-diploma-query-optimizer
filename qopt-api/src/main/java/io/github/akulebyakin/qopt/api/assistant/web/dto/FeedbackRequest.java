package io.github.akulebyakin.qopt.api.assistant.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Schema {@code FeedbackRequest}: thumbs up or down on an answer. */
@Schema(name = "FeedbackRequest")
public record FeedbackRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"UP", "DOWN"})
        @NotNull @Pattern(regexp = "UP|DOWN") String rating) {
}
