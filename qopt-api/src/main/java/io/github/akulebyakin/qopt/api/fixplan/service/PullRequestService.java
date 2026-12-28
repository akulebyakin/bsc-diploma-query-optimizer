package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.fixplan.persistence.PullRequestRow;
import io.github.akulebyakin.qopt.api.fixplan.persistence.PullRequestRows;
import io.github.akulebyakin.qopt.api.fixplan.persistence.RepositoryConnection;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * "Create pull request" (ADR 0092): starts the workflow in which Claude Code changes the code, opens the pull request
 * when the run has succeeded and follows it until it is merged or closed. GitHub cannot reach a platform on
 * localhost, so nothing arrives here by itself: qopt asks when somebody reads the plan, at most every
 * {@link #LOOK_EVERY}. Merging stays with people.
 */
public class PullRequestService {

    static final Duration LOOK_EVERY = Duration.ofSeconds(10);
    /** A start that never got its run, because the platform stopped in between. */
    static final Duration START_LIMIT = Duration.ofMinutes(2);

    private static final Logger log = LoggerFactory.getLogger(PullRequestService.class);
    /** GitHub allows 65,535 characters for all inputs of a workflow. */
    private static final int MAX_INSTRUCTIONS = 60_000;
    private static final int BRANCH_SUFFIX = 6;

    private final PullRequestRows rows;
    private final FixPlanService plan;
    private final RepositoryService repositories;
    private final GitHubClient github;
    private final CurrentUser currentUser;
    private final Clock clock;

    public PullRequestService(PullRequestRows rows, FixPlanService plan, RepositoryService repositories,
            GitHubClient github, CurrentUser currentUser, Clock clock) {
        this.rows = rows;
        this.plan = plan;
        this.repositories = repositories;
        this.github = github;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** The plan with the state of its pull request in GitHub now. */
    public FixPlanView plan(long projectId) {
        rows.latest(projectId).filter(r -> r.finishedAt() == null).ifPresent(r -> look(projectId, r));
        return plan.plan(projectId);
    }

    /**
     * Starts a change of the code. While another one is not finished nothing starts, and the plan shows that one.
     *
     * @throws ApiException {@code VALIDATION_FAILED} without a connected repository or for a fix that may not go into
     *                      the code yet
     */
    public FixPlanView create(long projectId, Set<Long> fixIds) {
        RepositoryConnection connection = rows.connection(projectId).orElseThrow(() -> new ApiException(
                ErrorCode.VALIDATION_FAILED, "the project is not connected to a repository"));
        List<PlannedFix> fixes = plan.readyForCode(projectId, fixIds);
        String instructions = FixInstructions.forWorkflow(fixes);
        if (instructions.length() > MAX_INSTRUCTIONS) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "too many fixes for one pull request");
        }
        rows.start(connection, fixIds, currentUser.id().orElse(null)).ifPresent(id -> {
            String branch = "qopt/fix-plan-" + id + "-" + UUID.randomUUID().toString().substring(0, BRANCH_SUFFIX);
            try {
                GitHubClient.Run run = github.start(token(connection), connection.repository(),
                        connection.baseBranch(), branch, instructions);
                rows.running(id, branch, run.id(), run.url());
                log.info("Pull request {} of project {} started: run {}", id, projectId, run.id());
            } catch (GitHubException e) {
                fail(id, e.kind() == GitHubException.Kind.NOT_FOUND ? PullRequestFailure.WORKFLOW_MISSING
                        : failure(e, PullRequestFailure.WORKFLOW_MISSING), e);
            }
        });
        return plan.plan(projectId);
    }

    private void look(long projectId, PullRequestRow row) {
        Instant now = clock.instant();
        if (!rows.takeTurn(row.id(), now.minus(LOOK_EVERY))) {
            return;
        }
        if (row.runId() == null) {
            if (row.startedAt().isBefore(now.minus(START_LIMIT))) {
                fail(row.id(), PullRequestFailure.GITHUB_UNAVAILABLE, null);
            }
            return;
        }
        try {
            String token = rows.connection(projectId).filter(c -> c.repository().equals(row.repository()))
                    .map(this::token).orElseThrow(PullRequestService::noAccess);
            if (row.number() == null) {
                lookAtRun(projectId, row, token);
            } else {
                lookAtPull(projectId, row, token, github.pull(token, row.repository(), row.number()));
            }
        } catch (GitHubException e) {
            if (e.kind() == GitHubException.Kind.UNAVAILABLE) {
                log.info("Pull request {} not checked: {}", row.id(), e.getMessage());
            } else {
                fail(row.id(), PullRequestFailure.NO_ACCESS, e);
            }
        }
    }

    private void lookAtRun(long projectId, PullRequestRow row, String token) {
        Boolean succeeded = github.runSucceeded(token, row.repository(), row.runId());
        if (succeeded == null) {
            return;
        }
        if (!succeeded) {
            fail(row.id(), PullRequestFailure.RUN_FAILED, null);
            return;
        }
        List<PlannedFix> fixes = plan.plan(projectId).fixes().stream().filter(f -> row.fixIds().contains(f.id()))
                .toList();
        GitHubClient.Pull pull;
        try {
            pull = github.open(token, row.repository(), row.baseBranch(), row.branch(), title(fixes), body(fixes));
        } catch (GitHubException e) {
            if (e.kind() == GitHubException.Kind.UNAVAILABLE) {
                throw e;
            }
            fail(row.id(), failure(e, PullRequestFailure.NOT_OPENED), e);
            return;
        }
        rows.opened(row.id(), pull.number(), pull.url(), PullRequestChecks.NONE.name());
        log.info("Pull request {} of project {} opened: number {}", row.id(), projectId, pull.number());
    }

    private void lookAtPull(long projectId, PullRequestRow row, String token, GitHubClient.Pull pull) {
        if (pull.mergedAt() != null) {
            if (rows.finished(row.id(), PullRequestStatus.MERGED.name(), null, null)) {
                plan.merged(projectId, row.fixIds(), row.startedBy(), pull.mergedAt());
                log.info("Pull request {} of project {} merged", row.id(), projectId);
            }
        } else if (!pull.open()) {
            rows.finished(row.id(), PullRequestStatus.CLOSED.name(), null, null);
        } else {
            rows.opened(row.id(), pull.number(), pull.url(),
                    github.checks(token, row.repository(), pull.commit()).name());
        }
    }

    private String token(RepositoryConnection connection) {
        return repositories.token(connection).orElseThrow(PullRequestService::noAccess);
    }

    private void fail(long id, PullRequestFailure failure, GitHubException cause) {
        rows.finished(id, PullRequestStatus.FAILED.name(), failure.name(), null);
        log.info("Pull request {} failed: {} {}", id, failure, cause == null ? "" : cause.getMessage());
    }

    private static GitHubException noAccess() {
        return new GitHubException(GitHubException.Kind.NO_ACCESS, "no token for the repository", null);
    }

    private static PullRequestFailure failure(GitHubException e, PullRequestFailure refused) {
        return switch (e.kind()) {
            case NO_ACCESS -> PullRequestFailure.NO_ACCESS;
            case UNAVAILABLE -> PullRequestFailure.GITHUB_UNAVAILABLE;
            case NOT_FOUND, REFUSED -> refused;
        };
    }

    static String title(List<PlannedFix> fixes) {
        return fixes.size() == 1 ? fixes.getFirst().title() : "Apply " + fixes.size() + " fixes of the qopt fix plan";
    }

    /** Which fixes, and whether a test has shown their effect; no statement, as a repository may be public. */
    static String body(List<PlannedFix> fixes) {
        return "Claude Code changed the code for these fixes of the [Query Optimizer](https://github.com/akulebyakin/"
                + "bsc-diploma-query-optimizer) fix plan. Review it like any other change.\n\n"
                + "| Fix | Tested on a database copy |\n|---|---|\n"
                + fixes.stream().map(f -> "| " + f.title().replace("|", "\\|") + " | " + tested(f) + " |")
                        .collect(Collectors.joining("\n")) + "\n";
    }

    private static String tested(PlannedFix fix) {
        if (fix.suggestion() == null || fix.suggestion().summary().verdict() == null) {
            return "**Not tested**";
        }
        Double speedup = fix.suggestion().summary().speedup();
        return fix.suggestion().summary().verdict() != VerdictCode.IMPROVES || speedup == null ? "no clear gain"
                : String.format(java.util.Locale.ROOT, "%.1f× faster", speedup);
    }
}
