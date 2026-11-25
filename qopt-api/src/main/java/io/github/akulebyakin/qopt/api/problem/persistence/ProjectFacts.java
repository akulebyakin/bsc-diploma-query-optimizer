package io.github.akulebyakin.qopt.api.problem.persistence;

/** What the problem list says about its project besides the rows (one native query, see {@link ProblemRepository}). */
public interface ProjectFacts {

    /** False when no project has the ID (404). */
    boolean getProjectExists();

    /** False when nothing was collected for the project yet (contract {@code hasQueries}, E-03). */
    boolean getHasQueries();

    /** {@code full_scan_status} of the latest analysis run, null when the project has none. */
    String getFullScanStatus();
}
