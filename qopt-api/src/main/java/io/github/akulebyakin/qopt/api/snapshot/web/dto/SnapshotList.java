package io.github.akulebyakin.qopt.api.snapshot.web.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code SnapshotList}: the copies and the ways to add one more (ADR 0078). */
@Schema(name = "SnapshotList")
public record SnapshotList(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Snapshot> items,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean folderConfigured,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, deprecated = true) List<String> files,
        @JsonInclude(JsonInclude.Include.NON_NULL) SnapshotFolder folder,
        @JsonInclude(JsonInclude.Include.NON_NULL) SnapshotUploadLimits upload) {
}
