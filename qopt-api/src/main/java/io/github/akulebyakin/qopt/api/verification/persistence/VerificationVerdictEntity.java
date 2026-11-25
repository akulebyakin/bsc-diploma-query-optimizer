package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Table {@code verification_verdict}: the statistical result of a finished verification (ADR 0006), one-to-one with
 * its run and keyed by it ({@code @MapsId}). Evidence is never edited, so mapped read-only.
 */
@Entity
@Immutable
@Table(name = "verification_verdict")
public class VerificationVerdictEntity {

    @Id
    @Column(name = "verification_run_id")
    private Long verificationRunId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "verification_run_id")
    private VerificationRunEntity run;

    @Enumerated(EnumType.STRING)
    @Column(name = "verdict", nullable = false, length = 20)
    private VerdictCode verdict;

    @Column(name = "ratio", nullable = false)
    private double ratio;

    @Column(name = "ci_lower", nullable = false)
    private double ciLower;

    @Column(name = "ci_upper", nullable = false)
    private double ciUpper;

    @Column(name = "welch_df", nullable = false)
    private double welchDf;

    @Column(name = "baseline_cv", nullable = false)
    private double baselineCv;

    @Column(name = "harmful", nullable = false)
    private boolean harmful;

    @Column(name = "bootstrap_lower")
    private Double bootstrapLower;

    @Column(name = "bootstrap_upper")
    private Double bootstrapUpper;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt;

    protected VerificationVerdictEntity() {
        // for JPA
    }

    public Long getVerificationRunId() {
        return verificationRunId;
    }

    public VerificationRunEntity getRun() {
        return run;
    }

    public VerdictCode getVerdict() {
        return verdict;
    }

    /** Ratio of geometric means, after / before. */
    public double getRatio() {
        return ratio;
    }

    public double getCiLower() {
        return ciLower;
    }

    public double getCiUpper() {
        return ciUpper;
    }

    public double getWelchDf() {
        return welchDf;
    }

    public double getBaselineCv() {
        return baselineCv;
    }

    public boolean isHarmful() {
        return harmful;
    }

    public Double getBootstrapLower() {
        return bootstrapLower;
    }

    public Double getBootstrapUpper() {
        return bootstrapUpper;
    }

    public Instant getComputedAt() {
        return computedAt;
    }
}
