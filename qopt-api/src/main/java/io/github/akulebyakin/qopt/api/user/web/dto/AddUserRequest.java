package io.github.akulebyakin.qopt.api.user.web.dto;

import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Schema {@code AddUserRequest} (SCR-13 "Add user": V-01, V-02, V-13, V-14, V-15). */
@Schema(name = "AddUserRequest")
public record AddUserRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "email", maxLength = 254)
        @NotBlank @Email @Size(max = 254) String email,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 200)
        @NotBlank @Size(min = 1, max = 200) String fullName,
        @ArraySchema(schema = @Schema(ref = "#/components/schemas/Role"), minItems = 1,
                arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED))
        @NotEmpty List<@NotNull PlatformRole> roles,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 12,
                accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotNull @Size(min = 12) String temporaryPassword) {

    @Override
    public String toString() {
        return "AddUserRequest[email=***, fullName=***, roles=" + roles + ", temporaryPassword=***]";
    }
}
