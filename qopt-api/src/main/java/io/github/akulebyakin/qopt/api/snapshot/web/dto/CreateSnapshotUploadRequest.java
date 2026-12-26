package io.github.akulebyakin.qopt.api.snapshot.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request body of {@code createSnapshotUpload}: the file as the browser knows it (ADR 0078). */
public record CreateSnapshotUploadRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 255)
        @NotBlank @Size(max = 255) String fileName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64", minimum = "1")
        @NotNull @Min(1) Long sizeBytes,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64")
        @NotNull Long lastModified) {
}
