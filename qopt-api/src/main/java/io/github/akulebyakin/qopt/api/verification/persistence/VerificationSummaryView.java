package io.github.akulebyakin.qopt.api.verification.persistence;

import java.math.BigDecimal;
import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * View {@code v_verification_summary} (US5.2): before and after statistics of every verification, computed from the
 * raw measurements (warm-up runs excluded), with the verdict and the speed-up interval.
 */
@Entity
@Immutable
@Table(name = "v_verification_summary")
public class VerificationSummaryView {

    @Id
    @Column(name = "verification_run_id")
    private Long verificationRunId;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "recommendation_id")
    private Long recommendationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private VerificationStatus status;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "before_runs")
    private Long beforeRuns;

    @Column(name = "before_median_ns")
    private Double beforeMedianNs;

    @Column(name = "before_p95_ns")
    private Double beforeP95Ns;

    @Column(name = "after_runs")
    private Long afterRuns;

    @Column(name = "after_median_ns")
    private Double afterMedianNs;

    @Column(name = "after_p95_ns")
    private Double afterP95Ns;

    @Column(name = "before_avg_statements")
    private BigDecimal beforeAvgStatements;

    @Column(name = "after_avg_statements")
    private BigDecimal afterAvgStatements;

    @Enumerated(EnumType.STRING)
    @Column(name = "verdict")
    private VerdictCode verdict;

    @Column(name = "ratio")
    private Double ratio;

    @Column(name = "speedup")
    private Double speedup;

    @Column(name = "speedup_ci_lower")
    private Double speedupCiLower;

    @Column(name = "speedup_ci_upper")
    private Double speedupCiUpper;

    @Column(name = "baseline_cv")
    private Double baselineCv;

    @Column(name = "latency_ms")
    private BigDecimal latencyMs;

    @Column(name = "requests_per_run")
    private Integer requestsPerRun;

    protected VerificationSummaryView() {
        // for JPA
    }

    public Long getVerificationRunId() {
        return verificationRunId;
    }

    public Long getProjectId() {
        return projectId;
    }

    public Long getRecommendationId() {
        return recommendationId;
    }

    public VerificationStatus getStatus() {
        return status;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public Long getBeforeRuns() {
        return beforeRuns;
    }

    public Double getBeforeMedianNs() {
        return beforeMedianNs;
    }

    public Double getBeforeP95Ns() {
        return beforeP95Ns;
    }

    public Long getAfterRuns() {
        return afterRuns;
    }

    public Double getAfterMedianNs() {
        return afterMedianNs;
    }

    public Double getAfterP95Ns() {
        return afterP95Ns;
    }

    public BigDecimal getBeforeAvgStatements() {
        return beforeAvgStatements;
    }

    public BigDecimal getAfterAvgStatements() {
        return afterAvgStatements;
    }

    public VerdictCode getVerdict() {
        return verdict;
    }

    public Double getRatio() {
        return ratio;
    }

    public Double getSpeedup() {
        return speedup;
    }

    public Double getSpeedupCiLower() {
        return speedupCiLower;
    }

    public Double getSpeedupCiUpper() {
        return speedupCiUpper;
    }

    public Double getBaselineCv() {
        return baselineCv;
    }

    public Integer getRequestsPerRun() {
        return requestsPerRun;
    }

    public BigDecimal getLatencyMs() {
        return latencyMs;
    }
}
