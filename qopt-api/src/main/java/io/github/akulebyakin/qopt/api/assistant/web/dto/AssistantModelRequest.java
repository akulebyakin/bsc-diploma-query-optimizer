package io.github.akulebyakin.qopt.api.assistant.web.dto;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Schema {@code AssistantModelRequest}: a model to save or test; the key is write-only. */
@Schema(name = "AssistantModelRequest")
public record AssistantModelRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                allowableValues = {"OPENAI", "GEMINI", "ANTHROPIC", "OPENROUTER", "CUSTOM"})
        @NotNull @Pattern(regexp = "OPENAI|GEMINI|ANTHROPIC|OPENROUTER|CUSTOM") String provider,
        @Schema(maxLength = 500, pattern = "^https?://\\S+$") @Size(max = 500)
        @Pattern(regexp = "^https?://\\S+$") String baseUrl,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 200, pattern = "^\\S+$")
        @NotBlank @Size(max = 200) @Pattern(regexp = "^\\S+$") String model,
        @Schema(maxLength = 500, pattern = "^\\S*$", writeOnly = true) @Size(max = 500)
        @Pattern(regexp = "^\\S*$") String apiKey,
        @Schema(maxLength = 20, pattern = "^[a-z]*$") @Size(max = 20) @Pattern(regexp = "^[a-z]*$")
        String reasoningEffort,
        @Schema(minimum = "0", maximum = "1000") @DecimalMin("0") @DecimalMax("1000") BigDecimal inputUsdPerMillion,
        @Schema(minimum = "0", maximum = "1000") @DecimalMin("0") @DecimalMax("1000")
        BigDecimal outputUsdPerMillion) {

    @Override
    public String toString() {
        // never print the key
        return "AssistantModelRequest[provider=" + provider + ", model=" + model + "]";
    }
}
