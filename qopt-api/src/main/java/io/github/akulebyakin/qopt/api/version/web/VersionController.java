package io.github.akulebyakin.qopt.api.version.web;

import java.util.List;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.QueryValues;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.version.service.VersionComparisonService;
import io.github.akulebyakin.qopt.api.version.service.VersionTestService;
import io.github.akulebyakin.qopt.api.version.web.dto.VersionComparisonResponse;
import io.github.akulebyakin.qopt.api.version.web.dto.VersionList;
import io.github.akulebyakin.qopt.api.version.web.dto.VersionTestList;
import io.github.akulebyakin.qopt.api.version.web.dto.VersionTestResponse;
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

/**
 * Operations {@code listVersions} and {@code compareVersions} (ADR 0090), {@code listVersionTests} and
 * {@code getVersionTests} (ADR 0093) of {@code docs/api/openapi.yaml}.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "projects")
public class VersionController {

    private final VersionComparisonService versions;
    private final VersionTestService tests;

    public VersionController(VersionComparisonService versions, VersionTestService tests) {
        this.versions = versions;
        this.tests = tests;
    }

    @Operation(operationId = "listVersions", summary = "Versions of the application with recorded runs")
    @ApiResponse(responseCode = "200", description = "Versions", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = VersionList.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/versions", produces = MediaType.APPLICATION_JSON_VALUE)
    public VersionList listVersions(@Parameter(required = true) @PathVariable long projectId) {
        return VersionMapper.toDto(versions.versions(projectId));
    }

    @Operation(operationId = "compareVersions", summary = "Compare the recorded runs of two versions")
    @ApiResponse(responseCode = "200", description = "Comparison", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = VersionComparisonResponse.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/version-comparison", produces = MediaType.APPLICATION_JSON_VALUE)
    public VersionComparisonResponse compareVersions(
            @Parameter(required = true) @PathVariable long projectId,
            @Parameter(description = "Earlier version, compared exactly", required = true)
            @RequestParam String before,
            @Parameter(description = "Later version, compared exactly", required = true)
            @RequestParam String after,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"APPLICATION", "TESTS"},
                    defaultValue = "APPLICATION"))
            @RequestParam(defaultValue = "APPLICATION") String source) {
        return VersionMapper.toDto(versions.compare(projectId,
                QueryValues.oneOf("source", source, List.of("APPLICATION", "TESTS")), before, after));
    }

    @Operation(operationId = "listVersionTests", summary = "Versions tested under equal conditions")
    @ApiResponse(responseCode = "200", description = "Pairs of versions", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = VersionTestList.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/version-tests", produces = MediaType.APPLICATION_JSON_VALUE)
    public VersionTestList listVersionTests(@Parameter(required = true) @PathVariable long projectId) {
        return VersionMapper.toList(tests.pairs(projectId));
    }

    @Operation(operationId = "getVersionTests", summary = "Tests of two versions under equal conditions")
    @ApiResponse(responseCode = "200", description = "Tests", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = VersionTestResponse.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/version-tests/result", produces = MediaType.APPLICATION_JSON_VALUE)
    public VersionTestResponse getVersionTests(
            @Parameter(required = true) @PathVariable long projectId,
            @Parameter(description = "The version that is replaced, compared exactly", required = true)
            @RequestParam String before,
            @Parameter(description = "The new version, compared exactly", required = true)
            @RequestParam String after) {
        return VersionMapper.toDto(tests.tests(projectId, before, after));
    }
}
