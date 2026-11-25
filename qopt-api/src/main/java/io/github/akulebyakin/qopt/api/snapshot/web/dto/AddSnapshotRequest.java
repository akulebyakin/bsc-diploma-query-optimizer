package io.github.akulebyakin.qopt.api.snapshot.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request body of {@code addSnapshot}: the name of a file in the server folder (ADR 0010). */
public record AddSnapshotRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 255)
        @NotBlank @Size(max = 255) String fileName) {
}
