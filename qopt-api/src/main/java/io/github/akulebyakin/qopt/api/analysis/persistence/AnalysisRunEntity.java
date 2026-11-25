package io.github.akulebyakin.qopt.api.analysis.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Table {@code analysis_run}: one finished analysis of a project (written by the worker, ADR 0017). The API reads the
 * latest run for the experiment scripts ({@code getLatestAnalysis}), so it is mapped read-only; the thresholds and
 * plan counters are not mapped because no operation returns them.
 */
@Entity
@Immutable
@Table(name = "analysis_run")
public class AnalysisRunEntity {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "snapshot_id")
    private Long snapshotId;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at", nullable = false)
    private Instant finishedAt;

    @Column(name = "statements", nullable = false)
    private long statements;

    @Column(name = "requests", nullable = false)
    private long requests;

    @Column(name = "full_scan_status", nullable = false, length = 20)
    private String fullScanStatus;

    protected AnalysisRunEntity() {
        // for JPA
    }

    public Long getId() {
        return id;
    }

    public Long getProjectId() {
        return projectId;
    }

    /** Database copy used for the plans; null when none was restored. */
    public Long getSnapshotId() {
        return snapshotId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public long getStatements() {
        return statements;
    }

    public long getRequests() {
        return requests;
    }

    /** {@code DONE}, {@code PARTIAL} or {@code SKIPPED}. */
    public String getFullScanStatus() {
        return fullScanStatus;
    }
}
