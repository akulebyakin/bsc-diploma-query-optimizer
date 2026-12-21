package io.github.akulebyakin.qopt.api.problem.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * A problem of the list with the numbers of its latest detection (service side of the contract schema
 * {@code ProblemSummary}).
 *
 * @param activity executions of the problem's statement per part of the window, oldest first (ADR 0062)
 */
public record ProblemItem(long id, ProblemType type, ProblemStatus status, String title, String summary,
        String endpoint, String placeInCode, long calls, double shareOfTime, double totalDurationMs,
        Instant lastDetectedAt, List<Integer> activity) {

    public ProblemItem {
        activity = List.copyOf(activity);
    }
}
