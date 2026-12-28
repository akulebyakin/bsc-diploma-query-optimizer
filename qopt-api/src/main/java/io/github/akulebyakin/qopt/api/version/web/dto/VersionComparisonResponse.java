package io.github.akulebyakin.qopt.api.version.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code VersionComparison}: two versions of an application, compared per kind of work (ADR 0090). */
@Schema(name = "VersionComparison")
public record VersionComparisonResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"MEASURED_IN_USE", "TWO_TEST_RUNS"})
        String evidence,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Side before,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Side after,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int minimumRuns,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Work> works) {

    /** Schema {@code ComparedVersion}. */
    @Schema(name = "ComparedVersion")
    public record Side(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long runs,
            @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime firstRunAt,
            @Schema(types = {"string", "null"}, format = "date-time") OffsetDateTime lastRunAt) {
    }

    /** Schema {@code ComparedWork}: one endpoint, job, activity or listener; what is not known is left out. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(name = "ComparedWork")
    public record Work(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            Figures before,
            Figures after,
            @Schema(allowableValues = {"FEWER", "SAME", "MORE"}) String statements,
            Ratio database,
            Ratio response,
            @Schema(ref = "#/components/schemas/Verdict") VerdictCode verdict) {
    }

    /** Schema {@code WorkFigures}: a kind of work in one version. */
    @Schema(name = "WorkFigures")
    public record Figures(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long runs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double statementsPerRun,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double databaseMs,
            @Schema(types = {"number", "null"}) Double responseMs,
            @Schema(types = {"number", "null"}) Double heldMedianMs,
            @Schema(types = {"number", "null"}) Double heldMaxMs) {
    }

    /** Schema {@code TimeRatio}: time after / before with its interval. */
    @Schema(name = "TimeRatio")
    public record Ratio(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ratio,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ciLower,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ciUpper,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/Verdict")
            VerdictCode verdict) {
    }
}
