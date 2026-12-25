package io.github.akulebyakin.qopt.api.snapshot.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code SnapshotUploadLimits}: largest file and size of one part, in bytes. */
@Schema(name = "SnapshotUploadLimits")
public record SnapshotUploadLimits(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long maxBytes,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long partBytes) {
}
