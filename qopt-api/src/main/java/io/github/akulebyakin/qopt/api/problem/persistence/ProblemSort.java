package io.github.akulebyakin.qopt.api.problem.persistence;

/** Sort keys of the problem list (contract parameter {@code sort}); the problem ID is always the tie breaker. */
public enum ProblemSort {
    /** Share of the endpoint's time ({@code share_of_endpoint_time}), the default. */
    SHARE,
    /** Number of calls in the latest detection. */
    CALLS
}
