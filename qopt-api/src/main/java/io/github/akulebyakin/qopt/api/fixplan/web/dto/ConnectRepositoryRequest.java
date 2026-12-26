package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Schema {@code ConnectRepositoryRequest} (ADR 0092). */
@Schema(name = "ConnectRepositoryRequest")
public record ConnectRepositoryRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Size(max = 140) @Pattern(regexp = "^[A-Za-z0-9-]+/(?!\\.{1,2}$)[A-Za-z0-9._-]+$") String repository,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "password", writeOnly = true)
        @NotNull @Size(max = 255) @Pattern(regexp = "^[A-Za-z0-9_]+$") String token) {

    @Override
    public String toString() {
        // never print the token
        return "ConnectRepositoryRequest[repository=" + repository + "]";
    }
}
