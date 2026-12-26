package io.github.akulebyakin.qopt.api.problem.service;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/** An open problem as the list of an endpoint names it, e.g. {@code GET /owners}. */
public record EndpointProblem(String endpoint, long id, ProblemType type, String title) {
}
