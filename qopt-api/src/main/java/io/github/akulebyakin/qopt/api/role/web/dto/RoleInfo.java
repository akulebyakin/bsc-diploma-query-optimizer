package io.github.akulebyakin.qopt.api.role.web.dto;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code RoleInfo} of {@code docs/api/openapi.yaml}. */
@Schema(name = "RoleInfo")
public record RoleInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/Role") PlatformRole code,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String description) {
}
