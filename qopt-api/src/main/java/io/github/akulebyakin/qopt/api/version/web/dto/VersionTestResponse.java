package io.github.akulebyakin.qopt.api.version.web.dto;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code VersionTests}: two versions tested under equal conditions (ADR 0093). */
@Schema(name = "VersionTests")
public record VersionTestResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "VERIFIED_IN_A_TEST") String evidence,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String before,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String after,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Test> tests,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> notTested) {

    /** Schema {@code VersionTest}: one scenario; what is not known is left out. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(name = "VersionTest")
    public record Test(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String measure,
            String scenario,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime testedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"DIFFERENT_RESULT", "TOO_NOISY",
                    "SLOWER", "FASTER", "NO_DIFFERENCE", "INCONCLUSIVE"}) String outcome,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Figures before,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Figures after,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Range time,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> differentFields,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> notCompared,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Statement> changedStatements) {
    }

    /** Schema {@code VersionTestFigures}. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(name = "VersionTestFigures")
    public record Figures(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int runs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double statementsPerRun,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double databaseMs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double responseMs,
            Double rowsReadPerRun) {
    }

    /** Schema {@code VersionTestRange}. */
    @Schema(name = "VersionTestRange")
    public record Range(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ratio,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ciLower,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ciUpper) {
    }

    /** Schema {@code ChangedStatement}. */
    @Schema(name = "ChangedStatement")
    public record Statement(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String sql,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long before,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = BigInteger.class) long after) {
    }
}
