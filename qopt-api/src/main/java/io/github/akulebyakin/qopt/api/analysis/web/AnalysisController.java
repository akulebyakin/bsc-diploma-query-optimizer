package io.github.akulebyakin.qopt.api.analysis.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.analysis.service.AnalysisRequest;
import io.github.akulebyakin.qopt.api.analysis.service.AnalysisService;
import io.github.akulebyakin.qopt.api.analysis.service.AnalysisSummary;
import io.github.akulebyakin.qopt.api.analysis.web.dto.AnalysisRequestedInfo;
import io.github.akulebyakin.qopt.api.analysis.web.dto.AnalysisSummaryInfo;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Analyses on demand for the experiment scripts (step B10): {@code startAnalysis} publishes
 * {@code AnalysisRequested} and answers 202; {@code getLatestAnalysis} returns the newest finished run.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "analyses")
public class AnalysisController {

    private final AnalysisService analyses;

    public AnalysisController(AnalysisService analyses) {
        this.analyses = analyses;
    }

    @Operation(operationId = "startAnalysis",
            summary = "Request an analysis of the collected queries (ADMINISTRATOR or the experiment script client)",
            description = "The analysis runs asynchronously in the worker (ADR 0018); poll "
                    + "`GET /projects/{projectId}/analyses/latest`\nuntil a run newer than `requestedAt` appears.\n")
    @ApiResponse(responseCode = "202", description = "Accepted; the analysis is requested", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = AnalysisRequestedInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.START_ANALYSIS)
    @PostMapping(path = "/projects/{projectId}/analyses", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AnalysisRequestedInfo startAnalysis(@PathVariable long projectId) {
        AnalysisRequest request = analyses.request(projectId);
        return new AnalysisRequestedInfo(request.projectId(), request.requestedAt());
    }

    @Operation(operationId = "getLatestAnalysis", summary = "Summary of the latest analysis run of the project")
    @ApiResponse(responseCode = "200", description = "Latest analysis", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = AnalysisSummaryInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404",
            description = "Unknown project, or no analysis has run yet (code `NOT_FOUND`)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/analyses/latest", produces = MediaType.APPLICATION_JSON_VALUE)
    public AnalysisSummaryInfo getLatestAnalysis(@PathVariable long projectId) {
        return toInfo(analyses.latest(projectId));
    }

    static AnalysisSummaryInfo toInfo(AnalysisSummary s) {
        return new AnalysisSummaryInfo(s.id(), s.projectId(), s.snapshotId(), s.startedAt(), s.finishedAt(),
                s.statements(), s.requests(), s.fullScanStatus(), Math.toIntExact(s.problemsDetected()));
    }
}
