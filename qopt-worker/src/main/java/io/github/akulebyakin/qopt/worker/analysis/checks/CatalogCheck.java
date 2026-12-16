package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.List;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;

/**
 * A check over the catalog of the analysis copy (ADR 0050), run once per analysis. A problem needs a statement, so a
 * finding is attached to an observed statement on the object it is about; without one there is no finding.
 */
public interface CatalogCheck {

    /**
     * @param session the analysis copy
     * @param groups  every fingerprint group of the run
     */
    List<CheckFinding> check(AnalysisDatabase.Session session, List<FingerprintGroup> groups);
}
