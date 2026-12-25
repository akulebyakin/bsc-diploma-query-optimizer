package io.github.akulebyakin.qopt.api.snapshot.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code SnapshotFolder}: the server folder as an operator sees it on the host, and its dump files. */
@Schema(name = "SnapshotFolder")
public record SnapshotFolder(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String path,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SnapshotFolderFile> files) {
}
