package io.github.akulebyakin.qopt.api.problem.service;

import java.time.Duration;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * Parameters of the problem list as the web layer validated them.
 *
 * @param endpoint  exact endpoint name or null
 * @param type      problem type or null
 * @param status    problem status; null = all (contract value {@code ALL})
 * @param period    only problems last detected within this period before now
 * @param search    search text or null
 * @param byCalls   sort by calls instead of share of time
 * @param ascending sort direction
 * @param page      page from 0
 * @param size      page size
 */
public record ProblemFilter(String endpoint, ProblemType type, ProblemStatus status, Duration period, String search,
        boolean byCalls, boolean ascending, int page, int size) {
}
