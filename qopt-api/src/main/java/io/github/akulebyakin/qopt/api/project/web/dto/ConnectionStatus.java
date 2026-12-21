package io.github.akulebyakin.qopt.api.project.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ConnectionStatus} (SCR-04). */
@Schema(name = "ConnectionStatus")
public record ConnectionStatus(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/ConnectionState")
        String state,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime waitingSince,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime firstQueryAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long queries,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long endpoints,
        @Schema(types = {"string", "null"}, description = "Last 4 characters of the key") String tokenHint,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime tokenCreatedAt,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime lastSeenAt,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime lastDataAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long rejectedRequests,
        @Schema(types = {"string", "null"}) String replacedKeyHint) {
}
