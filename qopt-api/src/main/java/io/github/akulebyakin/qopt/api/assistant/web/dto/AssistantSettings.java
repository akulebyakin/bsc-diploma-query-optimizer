package io.github.akulebyakin.qopt.api.assistant.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AssistantSettings}: the models of the assistant as an administrator sees them (ADR 0054). */
@Schema(name = "AssistantSettings")
public record AssistantSettings(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean enabled,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean keysCanBeStored,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED))
        List<AssistantModelSetting> models,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED))
        List<AssistantProvider> providers) {

    public AssistantSettings {
        models = List.copyOf(models);
        providers = List.copyOf(providers);
    }
}
