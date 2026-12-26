package io.github.akulebyakin.qopt.api.problem.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * A problem of the list with the numbers of its latest detection (service side of the contract schema
 * {@code ProblemSummary}).
 *
 * @param shareOfTime   share of the endpoint's database time, 0..1; null when it was not measured (ADR 0074)
 * @param leadProblemId the finding closest to the cause of the same query or the same missing index; the own id for a finding that leads
 * @param measure       how large the problem is (ADR 0081); null when its type has no such number
 * @param activity executions of the problem's statement per part of the window, oldest first (ADR 0062)
 */
public record ProblemItem(long id, ProblemType type, ProblemStatus status, String title, String summary,
        String endpoint, String placeInCode, long calls, Double shareOfTime, double totalDurationMs,
        Instant lastDetectedAt, long leadProblemId, ProblemMeasure measure,
        List<Integer> activity) {

    public ProblemItem {
        activity = List.copyOf(activity);
    }
}
