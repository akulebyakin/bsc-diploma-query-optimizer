package io.github.akulebyakin.qopt.api.version.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code VersionTestList}: pairs of versions tested under equal conditions (ADR 0093). */
@Schema(name = "VersionTestList")
public record VersionTestList(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Item> items) {

    /** Schema {@code TestedVersions}. */
    @Schema(name = "TestedVersions")
    public record Item(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String before,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String after,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long scenarios,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime lastTestedAt) {
    }
}
