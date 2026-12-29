package io.github.akulebyakin.qopt.api.live.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.List;

import io.github.akulebyakin.qopt.api.live.service.RunQueries.RunChoice;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code RunQueries}: queries inside the runs of one endpoint (ADR 0101); SQL without values. */
@Schema(name = "RunQueries")
public record RunQueriesResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long runs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Average> average,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long omittedQueries,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Run> recorded,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Latest> latest) {

    /** Schema {@code LatestRun}: one of the last runs. */
    @Schema(name = "LatestRun")
    public record Latest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime startedAt,
            @Schema(types = {"number", "null"}) Double durationMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double databaseMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long queries) {
    }

    /** Schema {@code AverageQuery}: one query over all runs. */
    @Schema(name = "AverageQuery")
    public record Average(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String query,
            @Schema(types = {"string", "null"}) String placeInCode,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double shareOfRuns,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double executions,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double durationMs,
            @Schema(types = {"number", "null"}) Double rowsRead) {
    }

    /** Schema {@code RecordedRun}: one run as it happened. */
    @Schema(name = "RecordedRun")
    public record Run(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = String.class,
                    allowableValues = {"TYPICAL", "SLOWEST"}) RunChoice choice,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime startedAt,
            @Schema(types = {"number", "null"}) Double durationMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Query> queries,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class)
            long omittedQueries) {
    }

    /** Schema {@code RunQuery}: one query of a recorded run. */
    @Schema(name = "RunQuery")
    public record Query(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String query,
            @Schema(types = {"string", "null"}) String placeInCode,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long executions,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double durationMs,
            @Schema(types = {"number", "null"}) Double rowsRead,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Bar> bars) {
    }

    /** Schema {@code RunQueryBar}: when the query ran, from the start of the run. */
    @Schema(name = "RunQueryBar")
    public record Bar(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double startMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double endMs) {
    }
}
