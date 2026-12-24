package io.github.akulebyakin.qopt.api.project.web.dto;

import java.time.OffsetDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ProjectMember} of {@code docs/api/openapi.yaml} (ADR 0073). */
@Schema(name = "ProjectMember")
public record ProjectMember(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long userId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Masked, except for the own account") String displayName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Masked, except for the own account") String email,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Registered the project; cannot be removed") boolean owner,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime addedAt) {
}
