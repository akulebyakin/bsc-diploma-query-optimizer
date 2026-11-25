package io.github.akulebyakin.qopt.api.problem.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.project.persistence.ProjectEntity;
import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code problem}: a detected inefficiency, stable across analysis runs. Written only by the worker (ADR 0017),
 * so read-only here. The references to {@code query_fingerprint}, {@code endpoint} and {@code code_location} are kept
 * as IDs; their entities come with the problem detail (step B9).
 */
@Entity
@Immutable
@Table(name = "problem")
public class ProblemEntity {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private ProjectEntity project;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "problem_key", nullable = false, length = 64)
    private String problemKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private ProblemType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ProblemStatus status;

    @Column(name = "fingerprint_id", nullable = false)
    private Long fingerprintId;

    @Column(name = "endpoint_id")
    private Long endpointId;

    @Column(name = "code_location_id")
    private Long codeLocationId;

    @Column(name = "first_detected_at", nullable = false)
    private Instant firstDetectedAt;

    @Column(name = "last_detected_at", nullable = false)
    private Instant lastDetectedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ProblemEntity() {
        // for JPA
    }

    public Long getId() {
        return id;
    }

    public ProjectEntity getProject() {
        return project;
    }

    public String getProblemKey() {
        return problemKey;
    }

    public ProblemType getType() {
        return type;
    }

    public ProblemStatus getStatus() {
        return status;
    }

    public Long getFingerprintId() {
        return fingerprintId;
    }

    public Long getEndpointId() {
        return endpointId;
    }

    public Long getCodeLocationId() {
        return codeLocationId;
    }

    public Instant getFirstDetectedAt() {
        return firstDetectedAt;
    }

    public Instant getLastDetectedAt() {
        return lastDetectedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
