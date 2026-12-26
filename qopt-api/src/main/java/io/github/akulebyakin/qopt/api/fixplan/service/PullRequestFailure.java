package io.github.akulebyakin.qopt.api.fixplan.service;

/** Why there is no pull request (ADR 0092). */
public enum PullRequestFailure {
    /** GitHub refused the token, or the repository was disconnected. */
    NO_ACCESS,
    WORKFLOW_MISSING,
    /** The workflow run failed: Claude Code, its key, or a runner. */
    RUN_FAILED,
    /** The run succeeded, but GitHub refused to open the pull request. */
    NOT_OPENED,
    GITHUB_UNAVAILABLE
}
