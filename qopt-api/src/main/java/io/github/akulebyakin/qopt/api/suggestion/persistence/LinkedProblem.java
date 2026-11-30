package io.github.akulebyakin.qopt.api.suggestion.persistence;

/** A further problem of a recommendation ({@code recommendation_problem}, ADR 0034). */
public record LinkedProblem(long recommendationId, long problemId) {
}
