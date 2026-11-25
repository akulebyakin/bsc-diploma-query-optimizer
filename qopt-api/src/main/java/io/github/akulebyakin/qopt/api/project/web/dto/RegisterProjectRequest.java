package io.github.akulebyakin.qopt.api.project.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Schema {@code RegisterProjectRequest}: a name of 1 to 100 characters, not only spaces (ERR-03 for duplicates). */
@Schema(name = "RegisterProjectRequest")
public record RegisterProjectRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 100)
        @NotBlank @Size(min = 1, max = 100) String name) {
}
