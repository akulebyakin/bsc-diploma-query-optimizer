package io.github.akulebyakin.qopt.api.agent.web.dto;

import java.time.OffsetDateTime;

import io.github.akulebyakin.qopt.api.agent.service.AgentKeyView;
import io.github.akulebyakin.qopt.api.agent.service.AgentScope;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AgentKey}: a personal key of an AI agent, without the key itself (ADR 0063). */
@Schema(name = "AgentKey")
public record AgentKeyInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long projectId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String projectName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AgentScope scope,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String hint,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AgentKeyView.Status status,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime createdAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime expiresAt,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime lastUsedAt,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime revokedAt) {
}
