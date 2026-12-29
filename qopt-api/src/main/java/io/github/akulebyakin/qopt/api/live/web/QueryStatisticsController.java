package io.github.akulebyakin.qopt.api.live.web;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.QueryValues;
import io.github.akulebyakin.qopt.api.live.service.AnalyticsPeriod;
import io.github.akulebyakin.qopt.api.live.service.QueryOrigin;
import io.github.akulebyakin.qopt.api.live.service.QuerySort;
import io.github.akulebyakin.qopt.api.live.service.QueryStatisticsService;
import io.github.akulebyakin.qopt.api.live.web.dto.QueryStatisticsResponse;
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

/** Operation {@code getQueryStatistics} of {@code docs/api/openapi.yaml}: figures per query (ADR 0112). */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "projects")
public class QueryStatisticsController {

    private static final List<String> ORIGINS = Stream.concat(Stream.of("ALL"),
            Arrays.stream(QueryOrigin.values()).map(Enum::name)).toList();
    private static final List<String> SORTS = Arrays.stream(QuerySort.values()).map(Enum::name).toList();

    private final QueryStatisticsService statistics;

    public QueryStatisticsController(QueryStatisticsService statistics) {
        this.statistics = statistics;
    }

    @Operation(operationId = "getQueryStatistics", summary = "Figures per query and per origin over a period")
    @ApiResponse(responseCode = "200", description = "Statistics", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = QueryStatisticsResponse.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/live/query-statistics", produces = MediaType.APPLICATION_JSON_VALUE)
    public QueryStatisticsResponse getQueryStatistics(
            @Parameter(required = true) @PathVariable long projectId,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"5m", "1h", "24h", "7d", "all"},
                    defaultValue = "all"))
            @RequestParam(defaultValue = "all") String period,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"ALL", "APPLICATION", "TESTS"},
                    defaultValue = "ALL"))
            @RequestParam(defaultValue = "ALL") String source,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"ALL", "HTTP", "KAFKA", "RABBIT", "JMS",
                    "TEMPORAL", "JOB", "ASYNC", "OTHER"}, defaultValue = "ALL"))
            @RequestParam(defaultValue = "ALL") String origin,
            @Parameter(description = "Only queries of this endpoint, compared exactly")
            @RequestParam(required = false) String endpoint,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"TIME", "SLOWEST", "FREQUENT"},
                    defaultValue = "TIME"))
            @RequestParam(defaultValue = "TIME") String sort) {
        String wanted = QueryValues.oneOf("source", source, List.of("ALL", "APPLICATION", "TESTS"));
        String from = QueryValues.oneOf("origin", origin, ORIGINS);
        String order = QueryValues.oneOf("sort", sort, SORTS);
        return QueryStatisticsMapper.toDto(statistics.statistics(projectId,
                AnalyticsPeriod.of(QueryValues.oneOf("period", period, AnalyticsPeriod.CODES)),
                "ALL".equals(wanted) ? null : wanted, "ALL".equals(from) ? null : QueryOrigin.valueOf(from),
                QueryValues.blankToNull(endpoint), QuerySort.valueOf(order)));
    }
}
