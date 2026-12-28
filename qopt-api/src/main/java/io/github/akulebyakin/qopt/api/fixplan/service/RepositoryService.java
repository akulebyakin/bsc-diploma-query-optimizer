package io.github.akulebyakin.qopt.api.fixplan.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.fixplan.persistence.PullRequestRows;
import io.github.akulebyakin.qopt.api.fixplan.persistence.RepositoryConnection;
import io.github.akulebyakin.qopt.api.project.service.ProjectAccess;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.SecretCipher;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The GitHub repository of a project (ADR 0092): the owner of the project connects it through the GitHub App of the
 * platform (ADR 0102) or, without one, with a token that GitHub limits to this repository. A token goes in but never
 * comes out: neither a view, a log line nor an error holds it.
 */
public class RepositoryService {

    private static final Logger log = LoggerFactory.getLogger(RepositoryService.class);

    private static final int BRANCH_SUFFIX = 6;

    /**
     * @param repository             null when the project is not connected
     * @param appRegistered          the platform has a GitHub App
     * @param workflowPullRequestUrl open pull request that adds or changes the workflow; null when there is none
     */
    public record View(String repository, String baseBranch, boolean workflowFound, boolean canBeConnected,
            boolean appRegistered, String workflowPullRequestUrl) {
    }

    private final PullRequestRows rows;
    private final GitHubClient github;
    private final GitHubApp app;
    private final SecretCipher cipher;
    private final ProjectAccess access;
    private final CurrentUser currentUser;

    public RepositoryService(PullRequestRows rows, GitHubClient github, GitHubApp app, SecretCipher cipher,
            ProjectAccess access, CurrentUser currentUser) {
        this.rows = rows;
        this.github = github;
        this.app = app;
        this.cipher = cipher;
        this.access = access;
        this.currentUser = currentUser;
    }

    /** Looks for the workflow again while it is missing or its pull request is open, as a person merges it. */
    public View view(long projectId) {
        return rows.connection(projectId).map(connection -> {
            boolean found = connection.workflowFound();
            String pull = connection.workflowPullUrl();
            if (pull != null && workflowPullEnded(connection)) {
                rows.workflowPullEnded(projectId);
                pull = null;
            }
            if (!found) {
                found = workflowNow(connection);
                if (found) {
                    rows.workflowFound(projectId);
                }
            }
            return new View(connection.repository(), connection.baseBranch(), found, cipher.available(),
                    app.registered(), pull);
        }).orElseGet(() -> new View(null, null, false, cipher.available(), app.registered(), null));
    }

    /**
     * Connects the project after GitHub has accepted the access to this repository.
     *
     * @param token     token of a person for this repository, or null to use the GitHub App
     * @param userToken token of the person who chooses, from the sign-in at GitHub; null without one
     * @throws ApiException {@code FORBIDDEN} for a member, {@code VALIDATION_FAILED} on {@code token} or
     *                      {@code repository}, {@code GITHUB_UNAVAILABLE} without an answer or without a secret to
     *                      encrypt the token
     */
    public View connect(long projectId, String repository, String token, String userToken) {
        access.requireManager(projectId);
        if (!cipher.available()) {
            throw new ApiException(ErrorCode.GITHUB_UNAVAILABLE, "no secret to encrypt the token is configured");
        }
        if (token == null && userToken == null) {
            throw refused("token");
        }
        GitHubClient.Repository found;
        RepositoryConnection connection;
        try {
            // GitHub answers with the rights of the person, so nobody connects a repository of somebody else
            found = github.repository(token != null ? token : userToken, repository);
            Long installation = token != null ? null : app.installation(found.fullName());
            connection = new RepositoryConnection(projectId, found.fullName(), found.defaultBranch(),
                    token == null ? null : cipher.encrypt(token), installation, false, null, null, null);
            connection = withWorkflow(connection, found.mayWrite() && hasWorkflow(connection));
        } catch (GitHubException e) {
            log.info("Repository of project {} not connected: {}", projectId, e.getMessage());
            throw switch (e.kind()) {
                case NO_ACCESS -> refused(token != null ? "token" : "repository");
                case NOT_FOUND, REFUSED -> refused("repository");
                case UNAVAILABLE -> new ApiException(ErrorCode.GITHUB_UNAVAILABLE, "GitHub did not answer");
            };
        }
        if (!found.mayWrite()) {
            throw refused(token != null ? "token" : "repository");
        }
        rows.connect(connection, currentUser.id().orElse(null));
        log.info("Project {} connected to a repository by user {}", projectId, currentUser.id().orElse(null));
        return view(projectId);
    }

    /**
     * Opens a pull request that adds the workflow to the default branch, or changes its runner. A person merges it.
     *
     * @param labels labels of the runner on which Claude Code works
     * @throws ApiException {@code VALIDATION_FAILED} without a repository, or when GitHub refuses the change;
     *                      {@code GITHUB_UNAVAILABLE} without an answer
     */
    public View addWorkflow(long projectId, List<String> labels) {
        access.requireManager(projectId);
        RepositoryConnection connection = rows.connection(projectId).orElseThrow(() -> new ApiException(
                ErrorCode.VALIDATION_FAILED, "the project is not connected to a repository"));
        try {
            String token = requireToken(connection);
            String repository = connection.repository();
            String file = FixWorkflow.of(labels, bot(connection));
            GitHubClient.Content now = github.content(token, repository, connection.baseBranch(),
                    GitHubClient.WORKFLOW_FILE);
            if (now != null && now.text().equals(file)) {
                return view(projectId);
            }
            String branch = "qopt/workflow-" + UUID.randomUUID().toString().substring(0, BRANCH_SUFFIX);
            String title = now == null ? "Add the Query Optimizer workflow" : "Change the Query Optimizer workflow";
            github.createBranch(token, repository, connection.baseBranch(), branch);
            github.commit(token, repository, branch, GitHubClient.WORKFLOW_FILE, file, title,
                    now == null ? null : now.sha());
            GitHubClient.Pull pull = github.open(token, repository, connection.baseBranch(), branch, title,
                    workflowText(repository));
            rows.workflowPull(projectId, pull.number(), pull.url());
            log.info("Workflow of project {} proposed: pull request {}", projectId, pull.number());
            if (connection.workflowPullNumber() != null) {
                closeReplaced(connection, token);
            }
            return view(projectId);
        } catch (GitHubException e) {
            log.info("Workflow of project {} not proposed: {}", projectId, e.getMessage());
            throw e.kind() == GitHubException.Kind.UNAVAILABLE
                    ? new ApiException(ErrorCode.GITHUB_UNAVAILABLE, "GitHub did not answer")
                    : new ApiException(ErrorCode.VALIDATION_FAILED, "GitHub refused the change of the workflow");
        }
    }

    private void closeReplaced(RepositoryConnection connection, String token) {
        try {
            github.close(token, connection.repository(), connection.workflowPullNumber());
        } catch (GitHubException e) {
            log.info("Earlier workflow pull request of project {} stays open: {}", connection.projectId(),
                    e.getMessage());
        }
    }

    private static String workflowText(String repository) {
        return "\"Create pull request\" in the fix plan of Query Optimizer starts this workflow: Claude Code changes the "
                + "code on a new branch, and Query Optimizer opens the pull request. It never merges.\n\n"
                + "It needs one of these [secrets](https://github.com/" + repository + "/settings/secrets/actions): "
                + "`CLAUDE_CODE_OAUTH_TOKEN` (from `claude setup-token`) or `ANTHROPIC_API_KEY`.\n";
    }

    /** Deletes the token; an open pull request stays in GitHub, but qopt does not follow it any more. */
    public void disconnect(long projectId) {
        access.requireManager(projectId);
        rows.latest(projectId).filter(r -> r.finishedAt() == null).ifPresent(r -> rows.finished(r.id(),
                PullRequestStatus.FAILED.name(), PullRequestFailure.NO_ACCESS.name(), null));
        rows.disconnect(projectId);
        log.info("Project {} disconnected from its repository by user {}", projectId, currentUser.id().orElse(null));
    }

    /**
     * The token for a connection; empty when the secret of the deployment has changed since.
     *
     * @throws GitHubException when the GitHub App may not use the repository any more, or GitHub does not answer
     */
    Optional<String> token(RepositoryConnection connection) {
        if (connection.installationId() != null) {
            return Optional.of(app.token(connection.installationId(), connection.repository()));
        }
        try {
            return Optional.of(cipher.decrypt(connection.tokenEncrypted()));
        } catch (IllegalStateException e) {
            log.warn("The token of project {} cannot be read; connect the repository again", connection.projectId());
            return Optional.empty();
        }
    }

    private boolean workflowNow(RepositoryConnection connection) {
        try {
            return hasWorkflow(connection);
        } catch (GitHubException e) {
            log.info("Workflow of project {} not checked: {}", connection.projectId(), e.getMessage());
            return false;
        }
    }

    /** True when the default branch has a workflow that this connection can start. */
    private boolean hasWorkflow(RepositoryConnection connection) {
        String token = requireToken(connection);
        if (!github.hasWorkflow(token, connection.repository())) {
            return false;
        }
        if (connection.installationId() == null) {
            return true;
        }
        GitHubClient.Content file = github.content(token, connection.repository(), connection.baseBranch(),
                GitHubClient.WORKFLOW_FILE);
        return file != null && FixWorkflow.lets(bot(connection), file.text());
    }

    private boolean workflowPullEnded(RepositoryConnection connection) {
        try {
            return !github.pull(requireToken(connection), connection.repository(), connection.workflowPullNumber())
                    .open();
        } catch (GitHubException e) {
            log.info("Workflow pull request of project {} not checked: {}", connection.projectId(), e.getMessage());
            return false;
        }
    }

    private String requireToken(RepositoryConnection connection) {
        return token(connection).orElseThrow(() -> new GitHubException(GitHubException.Kind.NO_ACCESS,
                "no token for the repository", null));
    }

    private String bot(RepositoryConnection connection) {
        return connection.installationId() == null ? "" : app.slug().orElse("");
    }

    private static RepositoryConnection withWorkflow(RepositoryConnection c, boolean found) {
        return new RepositoryConnection(c.projectId(), c.repository(), c.baseBranch(), c.tokenEncrypted(),
                c.installationId(), found, c.workflowPullNumber(), c.workflowPullUrl(), c.connectedAt());
    }

    private static ApiException refused(String field) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, null, Map.of(ProblemFactory.FIELD_ERRORS,
                List.of(new ProblemFactory.FieldErrorItem(field, FieldErrorCode.OUT_OF_RANGE))));
    }
}
