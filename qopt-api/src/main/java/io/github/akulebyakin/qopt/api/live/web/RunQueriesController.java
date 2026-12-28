package io.github.akulebyakin.qopt.api.live.web;

import java.util.List;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.QueryValues;
import io.github.akulebyakin.qopt.api.live.service.AnalyticsPeriod;
import io.github.akulebyakin.qopt.api.live.service.RunQueriesService;
import io.github.akulebyakin.qopt.api.live.web.dto.RunQueriesResponse;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Operation {@code getRunQueries} of {@code docs/api/openapi.yaml}: the queries inside a run (ADR 0101). */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "projects")
public class RunQueriesController {

    private final RunQueriesService queries;

    public RunQueriesController(RunQueriesService queries) {
        this.queries = queries;
    }

    @Operation(operationId = "getRunQueries", summary = "Queries inside the runs of an endpoint")
    @ApiResponse(responseCode = "200", description = "Queries", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = RunQueriesResponse.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/live/queries", produces = MediaType.APPLICATION_JSON_VALUE)
    public RunQueriesResponse getRunQueries(
            @Parameter(required = true) @PathVariable long projectId,
            @Parameter(description = "Name of the endpoint, compared exactly", required = true)
            @RequestParam String endpoint,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"5m", "1h", "24h", "7d", "all"},
                    defaultValue = "all"))
            @RequestParam(defaultValue = "all") String period,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"ALL", "APPLICATION", "TESTS"},
                    defaultValue = "ALL"))
            @RequestParam(defaultValue = "ALL") String source) {
        String wanted = QueryValues.oneOf("source", source, List.of("ALL", "APPLICATION", "TESTS"));
        return RunQueriesMapper.toDto(queries.queries(projectId, endpoint,
                AnalyticsPeriod.of(QueryValues.oneOf("period", period, AnalyticsPeriod.CODES)),
                "ALL".equals(wanted) ? null : wanted));
    }
}
