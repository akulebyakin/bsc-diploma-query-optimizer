package io.github.akulebyakin.qopt.api.live.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Schema {@code EndpointAnalytics}: request times per endpoint over a period (ADR 0076). Times, counts, endpoint names
 * and titles of findings only; no SQL text, parameter values or personal data.
 */
@Schema(name = "EndpointAnalytics")
public record EndpointAnalyticsResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime startAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime endAt,
        @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime firstRequestAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long requests,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long measuredRequests,
        @Schema(types = {"number", "null"}) Double meanResponseMs,
        @Schema(types = {"number", "null"}) Double meanDatabaseMs,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long stepSeconds,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Point> series,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Endpoint> endpoints) {

    /** Schema {@code EndpointAnalyticsPoint}: requests that started in one step of the series. */
    @Schema(name = "EndpointAnalyticsPoint")
    public record Point(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime startAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long requests,
            @Schema(types = {"number", "null"}) Double meanResponseMs,
            @Schema(types = {"number", "null"}) Double p95ResponseMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double meanDatabaseMs) {
    }

    /** Schema {@code EndpointTimes}: one endpoint of the period. */
    @Schema(name = "EndpointTimes")
    public record Endpoint(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = String.class,
                    allowableValues = {"HTTP", "ACTIVITY", "JOB", "LISTENER", "ASYNC", "OTHER"}) EndpointKind kind,
            @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime lastRequestAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long requests,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long measuredRequests,
            @Schema(types = {"integer", "null"}) Long failedRequests,
            @Schema(types = {"number", "null"}) Double meanResponseMs,
            @Schema(types = {"number", "null"}) Double p95ResponseMs,
            @Schema(types = {"number", "null"}) Double minResponseMs,
            @Schema(types = {"number", "null"}) Double maxResponseMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double meanDatabaseMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double totalDatabaseMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double queriesPerRequest,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean isNew,
            @Schema(types = {"number", "null"}) Double databaseGrowth,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Problem> problems,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Suggestion> suggestions) {
    }

    /** Schema {@code EndpointProblem}: an open problem of the endpoint. */
    @Schema(name = "EndpointProblem")
    public record Problem(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/ProblemType")
            ProblemType type,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title) {
    }

    /** Schema {@code EndpointSuggestion}: a suggestion for a problem of the endpoint. */
    @Schema(name = "EndpointSuggestion")
    public record Suggestion(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long problemId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
            @Schema(ref = "#/components/schemas/NullableVerdict") VerdictCode verdict,
            @Schema(types = {"number", "null"}) Double speedup,
            @Schema(types = {"integer", "null"}) Long lastVerificationId) {
    }
}
