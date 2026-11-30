package io.github.akulebyakin.qopt.api.user.web.dto;

import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/** Schema {@code UserRolesRequest} (SCR-13 "Change roles", V-14; ADR 0038). */
@Schema(name = "UserRolesRequest")
public record UserRolesRequest(
        @ArraySchema(schema = @Schema(ref = "#/components/schemas/Role"), minItems = 1,
                arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED))
        @NotEmpty List<@NotNull PlatformRole> roles) {
}
