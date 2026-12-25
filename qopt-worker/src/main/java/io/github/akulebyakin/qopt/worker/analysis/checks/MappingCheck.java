package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * A check over the JPA mapping of the application (ADR 0064), run once per analysis with the newest mapping report.
 * A mapping defect is reported only when the trace shows statements it affects: a finding is attached to the most
 * expensive of them. A defect the workload never touches gives no finding.
 */
public interface MappingCheck {

    /**
     * One request in execution order, before {@link #check}: evidence that depends on the order of statements. A new
     * instance is used for every analysis run.
     *
     * @param report the newest mapping report of the project
     */
    default void acceptRequest(MappingReport report, List<StatementRow> request) {
    }

    /**
     * @param report         the newest mapping report of the project
     * @param groups         every fingerprint group of the run
     * @param endpointTotals total statement time per endpoint (may contain a null key)
     */
    List<CheckFinding> check(MappingReport report, List<FingerprintGroup> groups, Map<String, Long> endpointTotals);
}
