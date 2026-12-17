package io.github.akulebyakin.qopt.api.assistant.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AssistantModelSetting}: one slot as it is used now; the key itself is never returned. */
@Schema(name = "AssistantModelSetting")
public record AssistantModelSetting(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"PRIMARY", "FALLBACK"}) String slot,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                allowableValues = {"APPLICATION", "ENVIRONMENT", "NONE"})
        String source,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String provider,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String baseUrl,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String model,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean keySet,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String keyHint,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean keyUnreadable,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String reasoningEffort,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"number", "null"})
        BigDecimal inputUsdPerMillion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"number", "null"})
        BigDecimal outputUsdPerMillion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}, format = "date-time")
        Instant updatedAt) {
}
