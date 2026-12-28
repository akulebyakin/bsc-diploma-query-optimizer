package io.github.akulebyakin.qopt.api.verification.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code verification_run}: a replay job (US4.1, ADR 0005). The API inserts it as {@code QUEUED} and may cancel
 * it (step B10); the worker sets the other statuses, the timings and the evidence. The composite foreign keys
 * {@code (recommendation_id, project_id)} and {@code (snapshot_id, project_id)} are mapped by the IDs, with
 * {@code project_id} as its own column that is never updated (ADR 0016).
 */
@Entity
@Table(name = "verification_run")
public class VerificationRunEntity {

    /** Column defaults of {@code verification_run} (V9); the worker replaces them with the values the replay used. */
    static final BigDecimal DEFAULT_CPU_LIMIT = new BigDecimal("2.00");
    static final int DEFAULT_MEMORY_LIMIT_MB = 2048;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private Long projectId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recommendation_id", nullable = false, updatable = false)
    private RecommendationEntity recommendation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id", nullable = false, updatable = false)
    private SnapshotEntity snapshot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by_user_id", updatable = false)
    private UserAccountEntity requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private VerificationStatus status;

    @Generated(event = EventType.INSERT)
    @Column(name = "requested_at", nullable = false, insertable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "repetitions", nullable = false, updatable = false)
    private int repetitions;

    @Column(name = "warmup_runs", nullable = false, updatable = false)
    private int warmupRuns;

    @Column(name = "order_seed", nullable = false, updatable = false)
    private long orderSeed;

    @Column(name = "synthesis_seed", nullable = false, updatable = false)
    private long synthesisSeed;

    @Column(name = "latency_ms", nullable = false, precision = 8, scale = 3, updatable = false)
    private BigDecimal latencyMs;

    @Column(name = "cpu_limit", nullable = false, precision = 5, scale = 2, updatable = false)
    private BigDecimal cpuLimit;

    @Column(name = "memory_limit_mb", nullable = false, updatable = false)
    private int memoryLimitMb;

    @Column(name = "image_digest", length = 100)
    private String imageDigest;

    @Column(name = "batch_form", length = 20)
    private String batchForm;

    @Column(name = "failure_reason")
    private String failureReason;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "evidence", nullable = false)
    private Map<String, Object> evidence;

    /** Stored scenario the job runs (V23, ADR 0042); null for a job with the defaults. */
    @Column(name = "scenario_version_id", updatable = false)
    private Long scenarioVersionId;

    /** Code of the period whose recorded executions are replayed (V38, ADR 0086); null for older jobs. */
    @Column(name = "workload_period", length = 3, updatable = false)
    private String workloadPeriod;

    /** Step 2 to 4 of a running job, written by the worker (V49, ADR 0103). */
    @Column(name = "progress_step", insertable = false, updatable = false)
    private Integer progressStep;

    /** Measured run of step 3, counted over both variants. */
    @Column(name = "progress_run", insertable = false, updatable = false)
    private Integer progressRun;

    protected VerificationRunEntity() {
        // for JPA
    }

    /**
     * A new job in status {@code QUEUED} (step B10). Requested time, timings and evidence are filled in by the
     * database and the worker; the limits keep their column defaults until the worker records the values it used.
     * The latency is the one the worker applies (ADR 0035).
     */
    VerificationRunEntity(RecommendationEntity recommendation, SnapshotEntity snapshot, UserAccountEntity requestedBy,
            QueuedRun run) {
        this.projectId = run.projectId();
        this.recommendation = recommendation;
        this.snapshot = snapshot;
        this.requestedBy = requestedBy;
        this.status = VerificationStatus.QUEUED;
        this.repetitions = run.repetitions();
        this.warmupRuns = run.warmupRuns();
        this.orderSeed = run.orderSeed();
        this.synthesisSeed = run.synthesisSeed();
        this.latencyMs = run.latencyMs().setScale(3, java.math.RoundingMode.HALF_UP);
        this.cpuLimit = DEFAULT_CPU_LIMIT;
        this.memoryLimitMb = DEFAULT_MEMORY_LIMIT_MB;
        this.evidence = Map.of();
        this.scenarioVersionId = run.scenarioVersionId();
        this.workloadPeriod = run.workloadPeriod();
    }

    public Long getId() {
        return id;
    }

    public Long getProjectId() {
        return projectId;
    }

    public RecommendationEntity getRecommendation() {
        return recommendation;
    }

    public SnapshotEntity getSnapshot() {
        return snapshot;
    }

    public UserAccountEntity getRequestedBy() {
        return requestedBy;
    }

    public VerificationStatus getStatus() {
        return status;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public int getRepetitions() {
        return repetitions;
    }

    public int getWarmupRuns() {
        return warmupRuns;
    }

    public long getOrderSeed() {
        return orderSeed;
    }

    public long getSynthesisSeed() {
        return synthesisSeed;
    }

    public BigDecimal getLatencyMs() {
        return latencyMs;
    }

    public BigDecimal getCpuLimit() {
        return cpuLimit;
    }

    public int getMemoryLimitMb() {
        return memoryLimitMb;
    }

    public String getImageDigest() {
        return imageDigest;
    }

    /** {@code ANY_ARRAY} or {@code IN_LIST} for N+1 replays; null otherwise. */
    public String getBatchForm() {
        return batchForm;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public String getWorkloadPeriod() {
        return workloadPeriod;
    }

    public Integer getProgressStep() {
        return progressStep;
    }

    public Integer getProgressRun() {
        return progressRun;
    }

    public Long getScenarioVersionId() {
        return scenarioVersionId;
    }

    /** Remaining replay evidence (structure in docs/database/data-dictionary.md); never null. */
    public Map<String, Object> getEvidence() {
        return evidence == null ? Map.of() : Map.copyOf(evidence);
    }
}
