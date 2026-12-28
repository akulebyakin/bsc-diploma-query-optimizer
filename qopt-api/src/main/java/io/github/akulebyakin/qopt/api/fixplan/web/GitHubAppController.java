package io.github.akulebyakin.qopt.api.fixplan.web;

import java.net.URI;
import java.util.List;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.fixplan.service.GitHubApp;
import io.github.akulebyakin.qopt.api.fixplan.service.GitHubException;
import io.github.akulebyakin.qopt.api.fixplan.web.GitHubSession.Purpose;
import io.github.akulebyakin.qopt.api.fixplan.web.GitHubSession.Step;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.GitHubAppManifest;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.GitHubSignIn;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.RepositoryChoices;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.RepositoryChoices.RepositoryChoice;
import io.github.akulebyakin.qopt.api.project.service.ProjectAccess;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * The way through GitHub to a connected repository (ADR 0102): {@code registerGitHubApp} once per platform, then
 * {@code signInToGitHub}, {@code returnFromGitHub} and {@code listRepositoryChoices}.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "projects")
public class GitHubAppController {

    private static final String CALLBACK = "/github/callback";
    private static final String REPOSITORY = "/projects/{projectId}/repository";

    private final GitHubApp app;
    private final GitHubSession session;
    private final ProjectAccess access;

    public GitHubAppController(GitHubApp app, GitHubSession session, ProjectAccess access) {
        this.app = app;
        this.session = session;
        this.access = access;
    }

    @Operation(operationId = "registerGitHubApp", summary = "Start creating the GitHub App of the platform",
            description = "The browser posts `manifest` to `url` as a form; GitHub shows the App and creates it after "
                    + "a click. An existing App is replaced.")
    @ApiResponse(responseCode = "200", description = "Where to send the manifest", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = GitHubAppManifest.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.CONFIGURE_GITHUB)
    @PostMapping(path = REPOSITORY + "/github-app", produces = MediaType.APPLICATION_JSON_VALUE)
    public GitHubAppManifest registerGitHubApp(@PathVariable long projectId) {
        String state = session.begin(Purpose.REGISTER, projectId);
        return new GitHubAppManifest(app.registrationUrl(state), app.manifest(platform(), callback()));
    }

    @Operation(operationId = "signInToGitHub",
            summary = "Start the sign-in at GitHub (owner of the project or ADMINISTRATOR)",
            description = "The browser opens `url`. GitHub sends it back to `returnFromGitHub`.")
    @ApiResponse(responseCode = "200", description = "Page of GitHub to open", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = GitHubSignIn.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_PROJECT)
    @PostMapping(path = REPOSITORY + "/github-sign-in", produces = MediaType.APPLICATION_JSON_VALUE)
    public GitHubSignIn signInToGitHub(@PathVariable long projectId) {
        access.requireManager(projectId);
        if (!app.registered()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "the platform has no GitHub App");
        }
        return new GitHubSignIn(app.authorizationUrl(session.begin(Purpose.SIGN_IN, projectId), callback()));
    }

    @Operation(operationId = "listRepositoryChoices",
            summary = "Repositories to connect (owner of the project or ADMINISTRATOR)",
            description = "Those that the GitHub App may use and the person may push to.")
    @ApiResponse(responseCode = "200", description = "The repositories; none before the sign-in at GitHub", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RepositoryChoices.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "503", description = "GitHub did not answer (code `GITHUB_UNAVAILABLE`)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_PROJECT)
    @GetMapping(path = REPOSITORY + "/choices", produces = MediaType.APPLICATION_JSON_VALUE)
    public RepositoryChoices listRepositoryChoices(@PathVariable long projectId) {
        access.requireManager(projectId);
        String token = app.registered() ? session.userToken().orElse(null) : null;
        if (token == null) {
            return new RepositoryChoices(false, null, List.of());
        }
        try {
            return new RepositoryChoices(true, app.installationUrl(), app.choices(token).stream()
                    .map(c -> new RepositoryChoice(c.fullName(), c.isPrivate())).toList());
        } catch (GitHubException e) {
            if (e.kind() == GitHubException.Kind.UNAVAILABLE) {
                throw new ApiException(ErrorCode.GITHUB_UNAVAILABLE, "GitHub did not answer");
            }
            // the person has taken the permission back
            session.forgetToken();
            return new RepositoryChoices(false, null, List.of());
        }
    }

    @Operation(operationId = "returnFromGitHub", summary = "Where GitHub sends the browser back to",
            description = "Takes the one-time code when it belongs to a step that this session has started, then sends "
                    + "the browser to the GitHub settings of the project, or on to the choice of repositories. After a "
                    + "refusal the address ends with `?github=failed`.")
    @ApiResponse(responseCode = "302", description = "To the project settings or back to GitHub", content = @Content)
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(CALLBACK)
    public ResponseEntity<Void> returnFromGitHub(@RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(name = "setup_action", required = false) String setupAction) {
        Step step = session.end().orElse(null);
        if (step == null) {
            return to("/");
        }
        String settings = "/projects/" + step.projectId() + "/settings/repository";
        String failed = settings + "?github=failed";
        try {
            if (!step.state().equals(state)) {
                // after a choice of repositories GitHub may leave the state out: then the code is not used, and the
                // sign-in starts again with a state of its own
                return setupAction != null && step.purpose() == Purpose.SIGN_IN
                        ? to(app.authorizationUrl(session.begin(Purpose.SIGN_IN, step.projectId()), callback()))
                        : to(failed);
            }
            if (code == null) {
                return to(failed);
            }
            if (step.purpose() == Purpose.REGISTER) {
                app.register(code);
                return toInstallation(step.projectId());
            }
            session.keep(app.userToken(code));
            return setupAction == null && app.choices(session.userToken().orElseThrow()).isEmpty()
                    ? toInstallation(step.projectId()) : to(settings);
        } catch (GitHubException e) {
            return to(failed);
        }
    }

    private ResponseEntity<Void> toInstallation(long projectId) {
        return to(app.installationUrl() + "?state=" + session.begin(Purpose.SIGN_IN, projectId));
    }

    private static ResponseEntity<Void> to(String address) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(address)).build();
    }

    private static String platform() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
    }

    private static String callback() {
        return platform() + ApiPaths.V1 + CALLBACK;
    }
}
