package io.github.akulebyakin.qopt.api.version.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code VersionList}: versions of an application with recorded runs (ADR 0090). */
@Schema(name = "VersionList")
public record VersionList(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Item> items) {

    /** Schema {@code ApplicationVersion}. */
    @Schema(name = "ApplicationVersion")
    public record Item(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"APPLICATION", "TESTS"})
            String source,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long runs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime firstRunAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime lastRunAt) {
    }
}
