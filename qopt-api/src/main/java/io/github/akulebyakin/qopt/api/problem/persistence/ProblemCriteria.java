package io.github.akulebyakin.qopt.api.problem.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * Filter, search, sort and page of the problem list (operation {@code listProblems}). Null filter values mean "all".
 *
 * @param projectId    project of the problems
 * @param endpoint     exact endpoint name, e.g. {@code GET /owners}
 * @param type         problem type
 * @param status       problem status; null = every status
 * @param detectedFrom only open problems last detected at or after this time (the period); the
 *                     fixed and the rejected ones are history and always there (ADR 0107)
 * @param search       text searched case-insensitively in the query text, the endpoint and the place in code
 * @param sort         sort key
 * @param ascending    sort direction
 * @param page         page number from 0
 * @param size         rows per page
 */
public record ProblemCriteria(long projectId, String endpoint, ProblemType type, ProblemStatus status,
        Instant detectedFrom, String search, ProblemSort sort, boolean ascending, int page, int size) {
}
