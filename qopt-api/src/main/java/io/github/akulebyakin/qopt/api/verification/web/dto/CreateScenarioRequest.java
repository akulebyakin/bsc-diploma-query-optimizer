package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Schema {@code CreateScenarioRequest}: a scenario document to store as the suggestion's next version. */
@Schema(name = "CreateScenarioRequest")
public record CreateScenarioRequest(
        @Schema(types = {"string", "null"}, maxLength = 200) @Size(max = 200) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull Map<String, Object> document) {
}
