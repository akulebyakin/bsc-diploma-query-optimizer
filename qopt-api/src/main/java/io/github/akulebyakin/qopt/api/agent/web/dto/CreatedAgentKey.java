package io.github.akulebyakin.qopt.api.agent.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code CreatedAgentKey}: the new key's data and the plain key, returned once (ADR 0063). */
@Schema(name = "CreatedAgentKey")
public record CreatedAgentKey(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AgentKeyInfo key,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String agentKey) {

    @Override
    public String toString() {
        return "CreatedAgentKey[key=" + key + ", agentKey=***]";
    }
}
