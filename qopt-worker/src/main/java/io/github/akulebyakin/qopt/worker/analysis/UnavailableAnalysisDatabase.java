package io.github.akulebyakin.qopt.worker.analysis;

import java.util.Objects;

/** No analysis database for this run; the reason goes into the run's full-scan note. */
record UnavailableAnalysisDatabase(String reason) implements AnalysisDatabase {

    UnavailableAnalysisDatabase {
        Objects.requireNonNull(reason, "reason");
    }

    @Override
    public boolean configured() {
        return false;
    }

    @Override
    public Session open() {
        throw new IllegalStateException(reason);
    }

    @Override
    public String unavailableReason() {
        return reason;
    }
}
