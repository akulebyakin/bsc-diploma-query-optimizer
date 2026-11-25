package io.github.akulebyakin.qopt.api.session.web.dto;

import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Schema {@code CurrentUser} of the contract: the signed-in user.
 *
 * @param id            {@code user_account.id}
 * @param displayName   masked name, e.g. "A. P." (database function {@code mask_full_name})
 * @param email         own e-mail
 * @param roles         role codes, rights add up (UX spec 3.3)
 * @param lastProjectId project shown last; not stored yet, always {@code null}
 */
@Schema(name = "CurrentUser")
public record CurrentUserInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Masked name, e.g. \"A. P.\"")
        String displayName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED),
                schema = @Schema(ref = "#/components/schemas/Role")) List<PlatformRole> roles,
        @Schema(types = {"integer", "null"}, format = "int64") Long lastProjectId) {

    public CurrentUserInfo {
        roles = List.copyOf(roles);
    }
}
