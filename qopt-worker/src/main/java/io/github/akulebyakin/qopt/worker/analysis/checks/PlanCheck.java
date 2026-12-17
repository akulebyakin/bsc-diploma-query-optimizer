package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;

/**
 * A check over the generic plan of one SELECT fingerprint (ADR 0050). It runs after the full-scan step has planned
 * the fingerprint, so no plan is taken twice.
 */
public interface PlanCheck {

    /**
     * @param groups         the fingerprint's groups, one per endpoint, all with the same SQL
     * @param planJson       {@code EXPLAIN (GENERIC_PLAN, VERBOSE, FORMAT JSON)} of the statement
     * @param session        the analysis copy, for the catalog
     * @param byEndpoint     every group of the run by endpoint (null key for statements outside a request)
     * @param endpointTotals total statement time per endpoint
     */
    List<CheckFinding> check(List<FingerprintGroup> groups, String planJson, AnalysisDatabase.Session session,
                             Map<String, List<FingerprintGroup>> byEndpoint, Map<String, Long> endpointTotals);
}
