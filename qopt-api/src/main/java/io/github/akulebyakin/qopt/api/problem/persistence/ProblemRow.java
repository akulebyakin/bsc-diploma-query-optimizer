package io.github.akulebyakin.qopt.api.problem.persistence;

/**
 * One row of the problem list or the problem detail: the problem as {@code v_problem_list} shows it with the evidence
 * of its latest detection. At most one of the two evidence entities is set (by the problem type); both can be null
 * when the worker stored no evidence.
 */
public record ProblemRow(ProblemListView problem, NPlusOneEvidenceEntity nPlusOne, FullScanEvidenceEntity fullScan) {
}
