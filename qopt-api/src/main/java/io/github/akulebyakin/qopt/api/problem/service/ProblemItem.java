package io.github.akulebyakin.qopt.api.problem.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/** A problem of the list with the numbers of its latest detection (service side of the contract schema {@code ProblemSummary}). */
public record ProblemItem(long id, ProblemType type, ProblemStatus status, String title, String summary,
        String endpoint, String placeInCode, long calls, double shareOfTime, double totalDurationMs,
        Instant lastDetectedAt) {
}
