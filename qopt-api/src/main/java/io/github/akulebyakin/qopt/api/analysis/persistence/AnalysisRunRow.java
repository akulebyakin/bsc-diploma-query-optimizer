package io.github.akulebyakin.qopt.api.analysis.persistence;

import java.time.Instant;

/** An analysis run with the number of problems it detected (rows of {@code problem_detection}). */
public record AnalysisRunRow(Long id, Long projectId, Long snapshotId, Instant startedAt, Instant finishedAt,
        Long statements, Long requests, String fullScanStatus, Long problemsDetected) {
}
