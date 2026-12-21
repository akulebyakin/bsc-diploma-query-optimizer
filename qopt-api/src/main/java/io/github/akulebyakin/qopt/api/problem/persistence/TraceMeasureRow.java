package io.github.akulebyakin.qopt.api.problem.persistence;

import java.time.Instant;

/**
 * The trace of a problem's endpoint in one analysis (table {@code problem_trace_measure}, ADR 0065).
 *
 * @param measuredAt end of the analysis run
 * @param executions executions of the problem's statement on the endpoint; a JDBC batch counts once
 */
public record TraceMeasureRow(long analysisRunId, Instant measuredAt, long requests, long executions,
        long endpointStatements, int maxBatchSize) {
}
