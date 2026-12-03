package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ScenarioList}: stored versions, newest first, and the draft to edit (ADR 0042). */
@Schema(name = "ScenarioList")
public record ScenarioList(
        @Schema(types = {"object", "null"}) Map<String, Object> draft,
        @Schema(types = {"integer", "null"}, format = "int64") Long draftVerificationId,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED))
        List<ScenarioVersionInfo> items) {

    public ScenarioList {
        items = List.copyOf(items);
    }
}
