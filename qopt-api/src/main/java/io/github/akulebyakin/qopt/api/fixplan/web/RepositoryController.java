package io.github.akulebyakin.qopt.api.fixplan.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.fixplan.service.RepositoryService;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.AddWorkflowRequest;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.ConnectRepositoryRequest;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.ProjectRepositoryInfo;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operations {@code getRepository}, {@code connectRepository}, {@code disconnectRepository} (ADR 0092) and
 * {@code addWorkflow} (ADR 0102).
 */
@RestController
@RequestMapping(ApiPaths.V1 + "/projects/{projectId}/repository")
@Tag(name = "projects")
public class RepositoryController {

    private final RepositoryService repositories;
    private final GitHubSession github;

    public RepositoryController(RepositoryService repositories, GitHubSession github) {
        this.repositories = repositories;
        this.github = github;
    }

    @Operation(operationId = "getRepository", summary = "The GitHub repository of the project")
    @ApiResponse(responseCode = "200", description = "The repository, never its token", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ProjectRepositoryInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ProjectRepositoryInfo getRepository(@PathVariable long projectId) {
        return info(repositories.view(projectId));
    }

    @Operation(operationId = "connectRepository",
            summary = "Connect a GitHub repository (owner of the project or ADMINISTRATOR)",
            description = "Through the GitHub App after a sign-in at GitHub, or with a token. GitHub is asked first: "
                    + "422 on `token` or `repository` when it refuses.")
    @ApiResponse(responseCode = "200", description = "Connected; replaces an earlier repository and token", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ProjectRepositoryInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "503", description = "GitHub did not answer, or no secret to encrypt "
            + "the token is configured (code `GITHUB_UNAVAILABLE`)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_PROJECT)
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ProjectRepositoryInfo connectRepository(@PathVariable long projectId,
            @Valid @RequestBody ConnectRepositoryRequest request) {
        return info(repositories.connect(projectId, request.repository(), request.token(),
                github.userToken().orElse(null)));
    }

    @Operation(operationId = "addWorkflow",
            summary = "Open a pull request with the workflow (owner of the project or ADMINISTRATOR)",
            description = "Adds `.github/workflows/qopt-fix.yml` or changes its runner. A person merges it.")
    @ApiResponse(responseCode = "200", description = "The repository with the pull request", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ProjectRepositoryInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "503", description = "GitHub did not answer (code `GITHUB_UNAVAILABLE`)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_PROJECT)
    @PostMapping(path = "/workflow", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ProjectRepositoryInfo addWorkflow(@PathVariable long projectId,
            @Valid @RequestBody AddWorkflowRequest request) {
        return info(repositories.addWorkflow(projectId, request.runnerLabels()));
    }

    @Operation(operationId = "disconnectRepository",
            summary = "Delete the connection and its token (owner of the project or ADMINISTRATOR)")
    @ApiResponse(responseCode = "204", description = "Not connected any more", content = @Content)
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_PROJECT)
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnectRepository(@PathVariable long projectId) {
        repositories.disconnect(projectId);
    }

    private static ProjectRepositoryInfo info(RepositoryService.View view) {
        return new ProjectRepositoryInfo(view.repository(), view.baseBranch(), view.workflowFound(),
                view.canBeConnected(), view.appRegistered(), view.workflowPullRequestUrl());
    }
}
