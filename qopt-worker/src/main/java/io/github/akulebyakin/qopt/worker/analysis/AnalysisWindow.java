package io.github.akulebyakin.qopt.worker.analysis;

import java.time.Instant;
import java.util.List;

/**
 * The statements one analysis reads (ADR 0036, ADR 0084).
 *
 * @param since    start of the window; null for all statements
 * @param rareRuns IDs of runs before the window that are read as well: the last ones of rare background work
 */
public record AnalysisWindow(Instant since, List<String> rareRuns) {

    /** Every recorded statement. */
    public static final AnalysisWindow ALL = new AnalysisWindow(null, List.of());

    public AnalysisWindow {
        rareRuns = List.copyOf(rareRuns);
    }

    String[] runArray() {
        return rareRuns.toArray(String[]::new);
    }

    @Override
    public String toString() {
        return since + " and " + rareRuns.size() + " runs before";
    }
}
