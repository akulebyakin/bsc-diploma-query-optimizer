package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * A check over the trace (ADR 0050): it sees the statements of one request at a time, in execution order, like the
 * N+1 detector, and aggregates. A new instance is used for every analysis run.
 */
public interface RequestCheck {

    /** All statements of one request in execution order; every row has the same non-null request id. */
    void acceptRequest(List<StatementRow> request);

    /**
     * Findings after all requests were seen.
     *
     * @param endpointTotals total statement time per endpoint (may contain a null key)
     */
    List<CheckFinding> findings(Map<String, Long> endpointTotals);
}
