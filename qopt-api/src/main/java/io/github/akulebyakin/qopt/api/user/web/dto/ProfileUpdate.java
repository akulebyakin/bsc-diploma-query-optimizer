package io.github.akulebyakin.qopt.api.user.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Schema {@code ProfileUpdate}: the new full name, 1 to 200 characters, not only spaces (V-13, ADR 0055). */
@Schema(name = "ProfileUpdate")
public record ProfileUpdate(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 200)
        @NotBlank @Size(min = 1, max = 200) String fullName) {

    @Override
    public String toString() {
        return "ProfileUpdate[fullName=***]";
    }
}
