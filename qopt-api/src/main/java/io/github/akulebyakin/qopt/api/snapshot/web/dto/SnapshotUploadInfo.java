package io.github.akulebyakin.qopt.api.snapshot.web.dto;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code SnapshotUpload}: an unfinished upload; the next part starts at {@code offset}. */
@Schema(name = "SnapshotUpload")
public record SnapshotUploadInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long sizeBytes,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long offset,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long partBytes) {
}
