package io.github.akulebyakin.qopt.api.fixplan.service;

/** State of a change that was started with "Create pull request" (ADR 0092). */
public enum PullRequestStatus {
    /** Claude Code changes the code in GitHub Actions. */
    RUNNING,
    OPEN, MERGED, CLOSED,
    /** There is no pull request, or qopt cannot follow it any more; {@link PullRequestFailure} says why. */
    FAILED
}
