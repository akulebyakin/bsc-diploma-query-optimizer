package io.github.akulebyakin.qopt.api.snapshot.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code SnapshotFolderFile}: a dump file of the server folder that the project does not have yet. */
@Schema(name = "SnapshotFolderFile")
public record SnapshotFolderFile(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long sizeBytes) {
}
