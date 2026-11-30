package io.github.akulebyakin.qopt.api.verification.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.verification.service.ScenarioListView;
import io.github.akulebyakin.qopt.api.verification.service.ScenarioService;
import io.github.akulebyakin.qopt.api.verification.service.ScenarioVersionView;
import io.github.akulebyakin.qopt.api.verification.web.dto.CreateScenarioRequest;
import io.github.akulebyakin.qopt.api.verification.web.dto.ScenarioList;
import io.github.akulebyakin.qopt.api.verification.web.dto.ScenarioVersionInfo;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Scenario operations of {@code docs/api/openapi.yaml} (ADR 0042): {@code listScenarios} and {@code createScenario}.
 * A verification is started from a stored version with {@code startVerification} and its {@code scenarioVersionId}.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "verifications")
public class ScenarioController {

    private final ScenarioService scenarios;

    public ScenarioController(ScenarioService scenarios) {
        this.scenarios = scenarios;
    }

    @Operation(operationId = "listScenarios", summary = "Stored scenario versions of a suggestion and the draft")
    @ApiResponse(responseCode = "200", description = "Versions, newest first, and the draft", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ScenarioList.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/suggestions/{suggestionId}/scenarios", produces = MediaType.APPLICATION_JSON_VALUE)
    public ScenarioList listScenarios(@PathVariable long suggestionId) {
        ScenarioListView list = scenarios.list(suggestionId);
        return new ScenarioList(list.draft(), list.draftVerificationId(),
                list.items().stream().map(ScenarioController::toInfo).toList());
    }

    @Operation(operationId = "createScenario",
            summary = "Store a scenario version of a suggestion (DEVELOPER, TECH_LEAD or DBA)")
    @ApiResponse(responseCode = "201", description = "Stored", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = ScenarioVersionInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "The suggestion was merged (code `SUGGESTION_MERGED`)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = "Field errors or an invalid document (code `INVALID_SCENARIO`)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.START_VERIFICATION)
    @PostMapping(path = "/suggestions/{suggestionId}/scenarios", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ScenarioVersionInfo createScenario(@PathVariable long suggestionId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true)
            @Valid @RequestBody CreateScenarioRequest request) {
        return toInfo(scenarios.create(suggestionId, request.name(), request.document()));
    }

    static ScenarioVersionInfo toInfo(ScenarioVersionView v) {
        return new ScenarioVersionInfo(v.id(), v.suggestionId(), v.version(), v.name(), v.document(), v.sha256(),
                v.createdAt(), v.createdBy());
    }
}
