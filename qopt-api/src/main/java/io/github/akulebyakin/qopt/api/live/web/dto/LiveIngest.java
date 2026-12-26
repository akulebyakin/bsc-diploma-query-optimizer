package io.github.akulebyakin.qopt.api.live.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Schema {@code LiveIngest}: live ingest telemetry of one project, the body of {@code getLiveIngest} and the
 * {@code data} of every event of {@code streamLiveIngest}. Counts, times and endpoint names (route templates) only;
 * no SQL text, parameter values, keys or personal data.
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
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Window lastFiveMinutes,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Endpoint> slowestEndpoints,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double requestsPerSecond) {

    /** Schema {@code LiveIngestEndpoint}: statement time of one endpoint in the five-minute window. */
    @Schema(name = "LiveIngestEndpoint")
    public record Endpoint(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long statements,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long requests,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double meanDurationMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double p95DurationMs) {
    }

    /** Schema {@code LiveIngestWindow}: what arrived in a sliding window that ends at {@code generatedAt}. */
    @Schema(name = "LiveIngestWindow")
    public record Window(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long seconds,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long batches,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long statements,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double statementsPerSecond) {
    }
}
