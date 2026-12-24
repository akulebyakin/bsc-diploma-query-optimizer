package io.github.akulebyakin.qopt.api.project.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Schema {@code AddMemberRequest} (ADR 0073): the e-mail of an existing account. */
@Schema(name = "AddMemberRequest")
public record AddMemberRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "email", maxLength = 254)
        @NotBlank @Email @Size(max = 254) String email) {

    @Override
    public String toString() {
        return "AddMemberRequest[email=***]";
    }
}
