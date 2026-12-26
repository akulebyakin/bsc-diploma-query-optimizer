package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code Snapshot}: a registered database copy; {@code registeredBy} is a masked name. */
@Schema(name = "Snapshot")
public record SnapshotInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String serverVersion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long sizeBytes,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant registeredAt,
        @Schema(types = {"string", "null"}) String registeredBy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean uploaded) {
}
