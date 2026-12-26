package io.github.akulebyakin.qopt.api.live.web;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.QueryValues;
import io.github.akulebyakin.qopt.api.live.service.AnalyticsPeriod;
import io.github.akulebyakin.qopt.api.live.service.EndpointAnalyticsService;
import io.github.akulebyakin.qopt.api.live.web.dto.EndpointAnalyticsResponse;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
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

/** Operation {@code getEndpointAnalytics} of {@code docs/api/openapi.yaml}: the figures of the Live page (ADR 0076). */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "projects")
public class EndpointAnalyticsController {

    private static final List<String> KINDS = Stream.concat(Stream.of("ALL"),
            Arrays.stream(EndpointKind.values()).map(Enum::name)).toList();

    private final EndpointAnalyticsService analytics;

    public EndpointAnalyticsController(EndpointAnalyticsService analytics) {
        this.analytics = analytics;
    }

    @Operation(operationId = "getEndpointAnalytics", summary = "Request times per endpoint over a period")
    @ApiResponse(responseCode = "200", description = "Request times", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = EndpointAnalyticsResponse.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/live/analytics", produces = MediaType.APPLICATION_JSON_VALUE)
    public EndpointAnalyticsResponse getEndpointAnalytics(
            @Parameter(required = true) @PathVariable long projectId,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"5m", "1h", "24h", "7d", "all"},
                    defaultValue = "all"))
            @RequestParam(defaultValue = "all") String period,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"ALL", "APPLICATION", "TESTS"},
                    defaultValue = "ALL"))
            @RequestParam(defaultValue = "ALL") String source,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"ALL", "HTTP", "ACTIVITY", "JOB", "LISTENER",
                    "ASYNC", "OTHER"}, defaultValue = "ALL"))
            @RequestParam(defaultValue = "ALL") String kind,
            @Parameter(description = "Only this endpoint, compared exactly")
            @RequestParam(required = false) String endpoint) {
        String wanted = QueryValues.oneOf("source", source, List.of("ALL", "APPLICATION", "TESTS"));
        String work = QueryValues.oneOf("kind", kind, KINDS);
        return EndpointAnalyticsMapper.toDto(analytics.analytics(projectId,
                AnalyticsPeriod.of(QueryValues.oneOf("period", period, AnalyticsPeriod.CODES)),
                "ALL".equals(wanted) ? null : wanted,
                "ALL".equals(work) ? null : EndpointKind.valueOf(work), QueryValues.blankToNull(endpoint)));
    }
}
