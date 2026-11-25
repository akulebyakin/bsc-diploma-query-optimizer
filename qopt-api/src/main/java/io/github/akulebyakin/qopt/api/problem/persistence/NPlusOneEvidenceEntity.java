package io.github.akulebyakin.qopt.api.problem.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Table {@code n_plus_one_evidence}: why one detection of an N+1 problem was reported (repetitions per request and the
 * number of affected requests). Evidence of the worker, never edited, so mapped read-only (ADR 0016).
 */
@Entity
@Immutable
@Table(name = "n_plus_one_evidence")
public class NPlusOneEvidenceEntity {

    @EmbeddedId
    private ProblemDetectionId id;

    @Column(name = "parent_fingerprint_id")
    private Long parentFingerprintId;

    @Column(name = "repeat_max", nullable = false)
    private int repeatMax;

    @Column(name = "repeat_median", nullable = false)
    private double repeatMedian;

    @Column(name = "affected_requests", nullable = false)
    private int affectedRequests;

    protected NPlusOneEvidenceEntity() {
        // for JPA
    }

    public ProblemDetectionId getId() {
        return id;
    }

    /** Fingerprint of the statement that ran before the repeated one, if found. */
    public Long getParentFingerprintId() {
        return parentFingerprintId;
    }

    /** Most executions of the repeated statement in one request. */
    public int getRepeatMax() {
        return repeatMax;
    }

    public double getRepeatMedian() {
        return repeatMedian;
    }

    public int getAffectedRequests() {
        return affectedRequests;
    }
}
