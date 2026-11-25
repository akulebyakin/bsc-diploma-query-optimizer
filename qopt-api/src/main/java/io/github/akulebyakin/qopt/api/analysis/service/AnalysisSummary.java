package io.github.akulebyakin.qopt.api.analysis.service;

import java.time.Instant;

/**
 * A finished analysis run with the number of problems it detected (cache {@code latestAnalysis}).
 *
 * @param snapshotId     database copy used for the plans; null when none was restored
 * @param fullScanStatus {@code DONE}, {@code PARTIAL} or {@code SKIPPED} (no database copy, I-03)
 */
public record AnalysisSummary(long id, long projectId, Long snapshotId, Instant startedAt, Instant finishedAt,
        long statements, long requests, String fullScanStatus, long problemsDetected) {
}
