package io.github.akulebyakin.qopt.api.fixplan.service;

/** The workflow runs of the newest commit of a pull request together (ADR 0092). */
public enum PullRequestChecks {
    NONE, RUNNING, PASSED, FAILED
}
