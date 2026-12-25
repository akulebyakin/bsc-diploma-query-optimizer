package io.github.akulebyakin.qopt.api.snapshot.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code SnapshotList}: the copies and whether the server has a folder to add more from (I-10). */
@Schema(name = "SnapshotList")
public record SnapshotList(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Snapshot> items,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "False = I-10 and no \"Add database copy\"") boolean folderConfigured,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> files) {
}
