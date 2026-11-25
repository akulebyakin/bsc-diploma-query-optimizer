package io.github.akulebyakin.qopt.api.user.web.dto;

import java.time.OffsetDateTime;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code User} of {@code docs/api/openapi.yaml}. */
@Schema(name = "User")
public record User(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String displayName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Masked for others than administrators") String email,
        @ArraySchema(schema = @Schema(ref = "#/components/schemas/Role"),
                arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<PlatformRole> roles,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime lastSignInAt) {
}
