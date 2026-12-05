package io.github.akulebyakin.qopt.api.live.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Schema {@code LiveIngest}: live ingest telemetry of one project, the body of {@code getLiveIngest} and the
 * {@code data} of every event of {@code streamLiveIngest}. Counts and times only; no SQL text, parameter values,
 * keys or personal data.
 */
@Schema(name = "LiveIngest")
public record LiveIngest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long projectId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime generatedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long totalStatements,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long totalBatches,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long endpoints,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime lastReceivedAt,
        @Schema(types = {"integer", "null"}) Long lastBatchId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Window lastMinute,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Window lastFiveMinutes) {

    /** Schema {@code LiveIngestWindow}: what arrived in a sliding window that ends at {@code generatedAt}. */
    @Schema(name = "LiveIngestWindow")
    public record Window(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long seconds,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long batches,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long statements,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double statementsPerSecond) {
    }
}
