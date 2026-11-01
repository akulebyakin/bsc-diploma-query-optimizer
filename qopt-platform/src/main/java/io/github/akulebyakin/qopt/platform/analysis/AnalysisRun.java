package io.github.akulebyakin.qopt.platform.analysis;

import java.time.Instant;

/**
 * Result of one analysis of a project. {@code fullScanStatus} is {@code SKIPPED} with a note when no analysis database
 * is configured or reachable, or it is older than PostgreSQL 16; {@code PARTIAL} with a note when the time or
 * fingerprint limit stopped planning. The note also lists tables without statistics.
 */
public record AnalysisRun(
        Long id,
        long projectId,
        Instant startedAt,
        Instant finishedAt,
        long statements,
        long requests,
        int nPlusOneThreshold,
        long fullScanRowThreshold,
        String fullScanStatus,
        String fullScanNote,
        int plansExplained,
        int plansFailed,
        int nPlusOneProblems,
        int fullScanProblems,
        int recommendations) {

    public static final String DONE = "DONE";
    public static final String PARTIAL = "PARTIAL";
    public static final String SKIPPED = "SKIPPED";
}
