package io.github.akulebyakin.qopt.api.agent.web.dto;

import io.github.akulebyakin.qopt.api.agent.service.AgentScope;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Schema {@code CreateAgentKeyRequest}: a label, the one project the key reads and its scope (ADR 0063). */
@Schema(name = "CreateAgentKeyRequest")
public record CreateAgentKeyRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 100)
        @NotBlank @Size(min = 1, max = 100) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64", minimum = "1")
        @NotNull @Min(1) Long projectId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull AgentScope scope) {
}
