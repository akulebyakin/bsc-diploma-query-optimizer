package io.github.akulebyakin.qopt.api.user.web.dto;

import java.time.OffsetDateTime;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code Profile} of {@code docs/api/openapi.yaml}: the caller's own account, not masked (ADR 0055). */
@Schema(name = "Profile")
public record Profile(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
        @ArraySchema(schema = @Schema(ref = "#/components/schemas/Role"),
                arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<PlatformRole> roles,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime lastSignInAt) {
}
