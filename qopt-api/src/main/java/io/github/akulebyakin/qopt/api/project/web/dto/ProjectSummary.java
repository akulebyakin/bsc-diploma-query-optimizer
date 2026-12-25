package io.github.akulebyakin.qopt.api.project.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Schema {@code ProjectSummary} of {@code docs/api/openapi.yaml}. The counters are documented as {@code integer}
 * without a format, as in the contract ({@code BigInteger} only for the document; the values are {@code long}).
 */
@Schema(name = "ProjectSummary")
public record ProjectSummary(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "int64") long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 100) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long queriesLast24h,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long openProblems,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime registeredAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasSnapshot,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/ConnectionState")
        String connection,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime lastDataAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "The caller owns the project or is an administrator: may replace the key and choose the "
                        + "members") boolean canManage) {
}
