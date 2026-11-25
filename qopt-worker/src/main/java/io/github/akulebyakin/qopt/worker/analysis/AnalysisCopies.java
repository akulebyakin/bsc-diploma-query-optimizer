package io.github.akulebyakin.qopt.worker.analysis;

/** Gives the analysis database of a project: a copy of its data, never the target database (ADR 0005). */
@FunctionalInterface
public interface AnalysisCopies {

    /** The analysis database for one run; {@link AnalysisDatabase#configured()} is false when there is none. */
    AnalysisDatabase forProject(long projectId);
}
