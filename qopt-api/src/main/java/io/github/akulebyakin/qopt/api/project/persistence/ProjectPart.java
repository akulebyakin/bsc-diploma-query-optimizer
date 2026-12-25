package io.github.akulebyakin.qopt.api.project.persistence;

/** What an id in an API path names: a project itself or a row that belongs to exactly one project. */
public enum ProjectPart {
    PROJECT,
    PROBLEM,
    SUGGESTION,
    VERIFICATION
}
