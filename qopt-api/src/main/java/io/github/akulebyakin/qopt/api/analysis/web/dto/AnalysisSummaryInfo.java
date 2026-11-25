package io.github.akulebyakin.qopt.api.analysis.web.dto;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AnalysisSummary}: a finished analysis run with the number of problems it detected. */
@Schema(name = "AnalysisSummary",
        description = "A finished analysis run (table `analysis_run`) with the number of problems it detected")
public record AnalysisSummaryInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long projectId,
        @Schema(types = {"integer", "null"}, format = "int64", description = "Database copy used for the plans")
        Long snapshotId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant startedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant finishedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0", description = "Statements analyzed")
        long statements,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0", description = "Requests analyzed")
        long requests,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"DONE", "PARTIAL", "SKIPPED"},
                description = "SKIPPED = no database copy, so full scans were not checked (I-03)")
        String fullScanStatus,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int problemsDetected) {
}
