package io.github.akulebyakin.qopt.api.live.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.List;

import io.github.akulebyakin.qopt.api.live.service.QueryOrigin;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code QueryStatistics}: figures per query and per origin over a period (ADR 0112); SQL without values. */
@Schema(name = "QueryStatistics")
public record QueryStatisticsResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime startAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime endAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Figures total,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long stepSeconds,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Point> series,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Origin> origins,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Query> queries,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long omittedQueries,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Latest latest,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Runs> runs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Queue> queues) {

    /** Schema {@code RunOutcomes}: how the requests or runs of one origin ended (ADR 0113). */
    @Schema(name = "RunOutcomes")
    public record Runs(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = String.class, allowableValues = {
                    "HTTP", "KAFKA", "RABBIT", "JMS", "TEMPORAL", "JOB", "ASYNC", "OTHER"}) QueryOrigin origin,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long runs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long failed,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long retried,
            @Schema(types = {"number", "null"}) Double meanWaitMs) {
    }

    /** Schema {@code TopicLag}: unread messages of a Kafka topic (ADR 0113). */
    @Schema(name = "TopicLag")
    public record Queue(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String group,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String topic,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long messages,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime reportedAt) {
    }

    /** Schema {@code QueryFigures}: executions of a group of queries. */
    @Schema(name = "QueryFigures")
    public record Figures(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long executions,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long failed,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double totalMs,
            @Schema(types = {"number", "null"}) Double meanMs,
            @Schema(types = {"number", "null"}) Double p95Ms,
            @Schema(types = {"number", "null"}) Double maxMs) {
    }

    /** Schema {@code QueryStatisticsPoint}: executions that started in one step of the series. */
    @Schema(name = "QueryStatisticsPoint")
    public record Point(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime startAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long executions,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long failed,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double totalMs) {
    }

    /** Schema {@code OriginStatistics}: one technology that ran queries. */
    @Schema(name = "OriginStatistics")
    public record Origin(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = String.class, allowableValues = {
                    "HTTP", "KAFKA", "RABBIT", "JMS", "TEMPORAL", "JOB", "ASYNC", "OTHER"}) QueryOrigin origin,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Figures figures,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Point> series,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Endpoint> endpoints) {
    }

    /** Schema {@code EndpointQueryFigures}: the queries of one endpoint. */
    @Schema(name = "EndpointQueryFigures")
    public record Endpoint(
            @Schema(types = {"string", "null"}) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Figures figures) {
    }

    /** Schema {@code QueryEntry}: one query at one place in the code and one endpoint. */
    @Schema(name = "QueryEntry")
    public record Query(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String query,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = String.class, allowableValues = {
                    "HTTP", "KAFKA", "RABBIT", "JMS", "TEMPORAL", "JOB", "ASYNC", "OTHER"}) QueryOrigin origin,
            @Schema(types = {"string", "null"}) String endpoint,
            @Schema(types = {"string", "null"}) String placeInCode,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Figures figures,
            @Schema(types = {"number", "null"}) Double rowsRead,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Problem> problems) {
    }

    /** Schema {@code LatestQueries}: single executions of one minute. */
    @Schema(name = "LatestQueries")
    public record Latest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime startAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime endAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long executions,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<LatestQuery> queries,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Execution> shown) {
    }

    /** Schema {@code LatestQuery}: a query of the executions. */
    @Schema(name = "LatestQuery")
    public record LatestQuery(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String query,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = String.class, allowableValues = {
                    "HTTP", "KAFKA", "RABBIT", "JMS", "TEMPORAL", "JOB", "ASYNC", "OTHER"}) QueryOrigin origin,
            @Schema(types = {"string", "null"}) String endpoint) {
    }

    /** Schema {@code QueryExecution}: one execution. */
    @Schema(name = "QueryExecution")
    public record Execution(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime startedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double durationMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean failed,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) int queryIndex) {
    }

    /** Schema {@code QueryProblem}: an open problem of the query. */
    @Schema(name = "QueryProblem")
    public record Problem(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/ProblemType")
            ProblemType type) {
    }
}
