package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.List;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;

/**
 * A check over the JPA mapping of the application (ADR 0059), run once per analysis with the newest mapping report.
 * A mapping defect is reported only when the trace shows statements it affects: a finding is attached to the most
 * expensive of them. A defect the workload never touches gives no finding.
 */
public interface MappingCheck {

    /**
     * @param report the newest mapping report of the project
     * @param groups every fingerprint group of the run
     */
    List<CheckFinding> check(MappingReport report, List<FingerprintGroup> groups);
}
