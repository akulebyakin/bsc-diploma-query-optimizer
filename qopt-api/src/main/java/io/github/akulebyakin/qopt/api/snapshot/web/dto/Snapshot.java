package io.github.akulebyakin.qopt.api.snapshot.web.dto;

import java.time.OffsetDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code Snapshot} of {@code docs/api/openapi.yaml}; {@code registeredBy} is a masked name. */
@Schema(name = "Snapshot")
public record Snapshot(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String serverVersion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long sizeBytes,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime registeredAt,
        @Schema(types = {"string", "null"}) String registeredBy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean uploaded) {
}
