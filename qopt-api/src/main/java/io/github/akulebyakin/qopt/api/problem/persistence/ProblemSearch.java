package io.github.akulebyakin.qopt.api.problem.persistence;

import java.util.Optional;

import org.springframework.data.domain.Page;

/**
 * Queries of the problem pages that a derived or annotated repository method cannot express: the filtered page of
 * {@code v_problem_list} with the evidence of the latest detection, the same row for one problem, and the sample
 * request of an N+1 problem. Each method sends a fixed number of statements, whatever the number of rows.
 */
public interface ProblemSearch {

    /** Most statements of the sample request returned (the strip of SCR-06). */
    int MAX_SAMPLE = 200;

    /** One page of problems: the page query and the count query. */
    Page<ProblemRow> search(ProblemCriteria criteria);

    /** One problem with the evidence of its latest detection; empty when unknown or never detected. */
    Optional<ProblemRow> findRow(long problemId);

    /** Threshold of the detecting run and the statements of the request that ran the problem's statement most often. */
    RequestSample requestSample(long problemId, long analysisRunId);
}
