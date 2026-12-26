package io.github.akulebyakin.qopt.api.fixplan.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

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
 * The GitHub repository of a project (ADR 0092): the owner of the project connects it with a token that GitHub limits
 * to this repository. The token goes in but never comes out: neither a view, a log line nor an error holds it.
 */
public class RepositoryService {

    private static final Logger log = LoggerFactory.getLogger(RepositoryService.class);

    /** @param repository null when the project is not connected */
    public record View(String repository, String baseBranch, boolean workflowFound, boolean canBeConnected) {
    }

    private final PullRequestRows rows;
    private final GitHubClient github;
    private final SecretCipher cipher;
    private final ProjectAccess access;
    private final CurrentUser currentUser;

    public RepositoryService(PullRequestRows rows, GitHubClient github, SecretCipher cipher, ProjectAccess access,
            CurrentUser currentUser) {
        this.rows = rows;
        this.github = github;
        this.cipher = cipher;
        this.access = access;
        this.currentUser = currentUser;
    }

    /** Looks for the workflow again while it is missing, as a person adds it after connecting. */
    public View view(long projectId) {
        return rows.connection(projectId).map(connection -> {
            boolean found = connection.workflowFound();
            if (!found) {
                found = workflowNow(connection);
                if (found) {
                    rows.workflowFound(projectId);
                }
            }
            return new View(connection.repository(), connection.baseBranch(), found, cipher.available());
        }).orElseGet(() -> new View(null, null, false, cipher.available()));
    }

    /**
     * Connects the project after GitHub has accepted the token for this repository.
     *
     * @throws ApiException {@code FORBIDDEN} for a member, {@code VALIDATION_FAILED} on {@code token} or
     *                      {@code repository}, {@code GITHUB_UNAVAILABLE} without an answer or without a secret to
     *                      encrypt the token
     */
    public View connect(long projectId, String repository, String token) {
        access.requireManager(projectId);
        if (!cipher.available()) {
            throw new ApiException(ErrorCode.GITHUB_UNAVAILABLE, "no secret to encrypt the token is configured");
        }
        GitHubClient.Repository found;
        boolean workflow;
        try {
            found = github.repository(token, repository);
            workflow = github.hasWorkflow(token, repository);
        } catch (GitHubException e) {
            log.info("Repository of project {} not connected: {}", projectId, e.getMessage());
            throw switch (e.kind()) {
                case NO_ACCESS -> refused("token");
                case NOT_FOUND, REFUSED -> refused("repository");
                case UNAVAILABLE -> new ApiException(ErrorCode.GITHUB_UNAVAILABLE, "GitHub did not answer");
            };
        }
        if (!found.mayWrite()) {
            throw refused("token");
        }
        rows.connect(new RepositoryConnection(projectId, found.fullName(), found.defaultBranch(),
                cipher.encrypt(token), workflow, null), currentUser.id().orElse(null));
        log.info("Project {} connected to a repository by user {}", projectId, currentUser.id().orElse(null));
        return new View(found.fullName(), found.defaultBranch(), workflow, true);
    }

    /** Deletes the token; an open pull request stays in GitHub, but qopt does not follow it any more. */
    public void disconnect(long projectId) {
        access.requireManager(projectId);
        rows.latest(projectId).filter(r -> r.finishedAt() == null).ifPresent(r -> rows.finished(r.id(),
                PullRequestStatus.FAILED.name(), PullRequestFailure.NO_ACCESS.name(), null));
        rows.disconnect(projectId);
        log.info("Project {} disconnected from its repository by user {}", projectId, currentUser.id().orElse(null));
    }

    /** The token of a connection; empty when the secret of the deployment has changed since. */
    Optional<String> token(RepositoryConnection connection) {
        try {
            return Optional.of(cipher.decrypt(connection.tokenEncrypted()));
        } catch (IllegalStateException e) {
            log.warn("The token of project {} cannot be read; connect the repository again", connection.projectId());
            return Optional.empty();
        }
    }

    private boolean workflowNow(RepositoryConnection connection) {
        try {
            return token(connection).map(t -> github.hasWorkflow(t, connection.repository())).orElse(false);
        } catch (GitHubException e) {
            log.info("Workflow of project {} not checked: {}", connection.projectId(), e.getMessage());
            return false;
        }
    }

    private static ApiException refused(String field) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, null, Map.of(ProblemFactory.FIELD_ERRORS,
                List.of(new ProblemFactory.FieldErrorItem(field, FieldErrorCode.OUT_OF_RANGE))));
    }
}
