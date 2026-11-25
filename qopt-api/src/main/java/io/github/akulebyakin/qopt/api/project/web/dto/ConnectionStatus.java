package io.github.akulebyakin.qopt.api.project.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ConnectionStatus} (SCR-04). */
@Schema(name = "ConnectionStatus")
public record ConnectionStatus(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {WAITING, RECEIVING}) String state,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime waitingSince,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime firstQueryAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long queries,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long endpoints,
        @Schema(types = {"string", "null"}, description = "Last 4 characters of the key") String tokenHint,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime tokenCreatedAt) {

    /** Value of {@code state} until the first statement arrives. */
    public static final String WAITING = "WAITING";
    /** Value of {@code state} once statements arrive. */
    public static final String RECEIVING = "RECEIVING";
}
