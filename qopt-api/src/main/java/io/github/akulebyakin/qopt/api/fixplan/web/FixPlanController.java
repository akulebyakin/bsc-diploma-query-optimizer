package io.github.akulebyakin.qopt.api.fixplan.web;

import java.util.Set;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.fixplan.service.FixPlanService;
import io.github.akulebyakin.qopt.api.fixplan.service.PullRequestService;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.AddPlannedFixRequest;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.ApplicationUrlRequest;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.CodeChangedRequest;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.CreatePullRequestRequest;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.FixPlan;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The fix plan of a project (SCR-19, ADR 0091): {@code getFixPlan}, {@code addPlannedFix}, {@code removePlannedFix},
 * {@code markCodeChanged}, {@code undoCodeChanged}, {@code setApplicationUrl} (ADR 0107) and
 * {@code createPullRequest} (ADR 0092). Every change answers with the whole plan.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "suggestions")
public class FixPlanController {

    static final String PATH = "/projects/{projectId}/fix-plan";

    private final FixPlanService plan;
    private final PullRequestService pullRequests;

    public FixPlanController(FixPlanService plan, PullRequestService pullRequests) {
        this.plan = plan;
        this.pullRequests = pullRequests;
    }

    @Operation(operationId = "getFixPlan", summary = "The fix plan of the project (SCR-19)")
    @ApiResponse(responseCode = "200", description = "The plan, oldest entry first", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = FixPlan.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    public FixPlan getFixPlan(@PathVariable long projectId) {
        return FixPlanMapper.toPlan(pullRequests.plan(projectId));
    }

    @Operation(operationId = "addPlannedFix", summary = "Add a fix to the plan",
            description = "Adding it again changes nothing.")
    @ApiResponse(responseCode = "200", description = "The plan with the fix", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = FixPlan.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "The suggestion was merged into another one (code "
            + "`SUGGESTION_MERGED`)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.EDIT_FIX_PLAN)
    @PostMapping(path = PATH + "/fixes", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public FixPlan addPlannedFix(@PathVariable long projectId, @RequestBody AddPlannedFixRequest request) {
        if ((request.suggestionId() == null) == (request.problemId() == null)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "send either suggestionId or problemId");
        }
        return FixPlanMapper.toPlan(request.suggestionId() != null
                ? plan.addSuggestion(projectId, request.suggestionId())
                : plan.addProblem(projectId, request.problemId()));
    }

    @Operation(operationId = "removePlannedFix", summary = "Remove a fix from the plan",
            description = "The tests and the decision of its suggestion stay.")
    @ApiResponse(responseCode = "200", description = "The plan without the fix", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = FixPlan.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.EDIT_FIX_PLAN)
    @DeleteMapping(path = PATH + "/fixes/{fixId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public FixPlan removePlannedFix(@PathVariable long projectId, @PathVariable long fixId) {
        return FixPlanMapper.toPlan(plan.remove(projectId, fixId));
    }

    @Operation(operationId = "markCodeChanged", summary = "Record that fixes are in the code",
            description = "The platform then compares the requests that come after it with the earlier ones. A fix "
                    + "must be in the plan and tested with a gain, or impossible to test: its query changes data, or it is "
                    + "advice. Otherwise 422, and none is recorded.")
    @ApiResponse(responseCode = "200", description = "The plan; the fixes are checked live", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = FixPlan.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.EDIT_FIX_PLAN)
    @PostMapping(path = PATH + "/code-changed", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public FixPlan markCodeChanged(@PathVariable long projectId, @Valid @RequestBody CodeChangedRequest request) {
        return FixPlanMapper.toPlan(plan.codeChanged(projectId, Set.copyOf(request.fixIds())));
    }

    @Operation(operationId = "undoCodeChanged", summary = "Take back that a fix is in the code",
            description = "The fix waits for the change of the code again, also one that works live. Changes nothing "
                    + "in the code.")
    @ApiResponse(responseCode = "200", description = "The plan", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = FixPlan.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.EDIT_FIX_PLAN)
    @DeleteMapping(path = PATH + "/fixes/{fixId}/code-changed", produces = MediaType.APPLICATION_JSON_VALUE)
    public FixPlan undoCodeChanged(@PathVariable long projectId, @PathVariable long fixId) {
        return FixPlanMapper.toPlan(plan.codeNotChanged(projectId, fixId));
    }

    @Operation(operationId = "setApplicationUrl", summary = "Say where the application runs",
            description = "For links to its pages in the live check; null forgets it.")
    @ApiResponse(responseCode = "200", description = "The plan with the address", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = FixPlan.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.EDIT_FIX_PLAN)
    @PutMapping(path = PATH + "/application-url", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public FixPlan setApplicationUrl(@PathVariable long projectId, @Valid @RequestBody ApplicationUrlRequest request) {
        return FixPlanMapper.toPlan(plan.applicationUrl(projectId, request.applicationUrl()));
    }

    @Operation(operationId = "createPullRequest", summary = "Let Claude Code change the code and open a pull request",
            description = "Starts the workflow qopt-fix.yml in the connected repository. Starts nothing while another "
                    + "change is running or its pull request is open. A failure is in the pull request of the plan.")
    @ApiResponse(responseCode = "200", description = "The plan with the started change", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = FixPlan.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.EDIT_FIX_PLAN)
    @PostMapping(path = PATH + "/pull-request", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public FixPlan createPullRequest(@PathVariable long projectId,
            @Valid @RequestBody CreatePullRequestRequest request) {
        return FixPlanMapper.toPlan(pullRequests.create(projectId, Set.copyOf(request.fixIds())));
    }
}
