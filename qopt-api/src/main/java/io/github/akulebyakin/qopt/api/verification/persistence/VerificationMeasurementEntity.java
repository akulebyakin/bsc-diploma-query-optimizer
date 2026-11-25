package io.github.akulebyakin.qopt.api.verification.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Table {@code verification_measurement}: the raw time of one replay run (ADR 0005, kept as evidence). Written by the
 * worker only; the API reads the measured runs of a finished verification (SCR-09), so it is mapped read-only and by
 * the run's ID, without an association.
 */
@Entity
@Immutable
@Table(name = "verification_measurement")
public class VerificationMeasurementEntity {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "verification_run_id", nullable = false)
    private Long verificationRunId;

    @Column(name = "sequence_no", nullable = false)
    private int sequenceNo;

    @Column(name = "variant", nullable = false, length = 10)
    private String variant;

    @Column(name = "is_warmup", nullable = false)
    private boolean warmup;

    @Column(name = "duration_ns", nullable = false)
    private long durationNs;

    @Column(name = "statement_count", nullable = false)
    private int statementCount;

    protected VerificationMeasurementEntity() {
        // for JPA
    }

    public Long getId() {
        return id;
    }

    public Long getVerificationRunId() {
        return verificationRunId;
    }

    /** 1-based position in the interleaved order. */
    public int getSequenceNo() {
        return sequenceNo;
    }

    /** {@code BEFORE} or {@code AFTER}. */
    public String getVariant() {
        return variant;
    }

    public boolean isWarmup() {
        return warmup;
    }

    public long getDurationNs() {
        return durationNs;
    }

    public int getStatementCount() {
        return statementCount;
    }
}
