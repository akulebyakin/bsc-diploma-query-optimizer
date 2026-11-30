package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.problem.persistence.ProblemEntity;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code recommendation} (a "suggestion" in the contract) with one table per kind, mapped as JOINED inheritance
 * with the discriminator column {@code kind} (ADR 0016). Created by the worker; the API changes only the status (a
 * decision, step B9, through {@link RecommendationStatusEntity}), so every other column is not updatable. The status
 * history is written by a trigger.
 */
@Entity
@Table(name = "recommendation")
@Inheritance(strategy = InheritanceType.JOINED)
@DiscriminatorColumn(name = "kind", discriminatorType = DiscriminatorType.STRING, length = 20)
public abstract class RecommendationEntity {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private Long projectId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "problem_id", nullable = false, updatable = false)
    private ProblemEntity problem;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "recommendation_key", nullable = false, length = 64, updatable = false)
    private String recommendationKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 20, insertable = false, updatable = false)
    private RecommendationKind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RecommendationStatus status;

    @Column(name = "origin", nullable = false, length = 20, updatable = false)
    private String origin;

    @Column(name = "summary", nullable = false, updatable = false)
    private String summary;

    @Column(name = "before_sql", nullable = false, updatable = false)
    private String beforeSql;

    @Column(name = "merged_into_id", insertable = false, updatable = false)
    private Long mergedIntoId;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private Instant updatedAt;

    protected RecommendationEntity() {
        // for JPA
    }

    public Long getId() {
        return id;
    }

    public Long getProjectId() {
        return projectId;
    }

    public ProblemEntity getProblem() {
        return problem;
    }

    public String getRecommendationKey() {
        return recommendationKey;
    }

    public RecommendationKind getKind() {
        return kind;
    }

    public RecommendationStatus getStatus() {
        return status;
    }

    /** {@code DETECTOR} or {@code ASSISTANT} (ADR 0027). */
    public String getOrigin() {
        return origin;
    }

    public String getSummary() {
        return summary;
    }

    public String getBeforeSql() {
        return beforeSql;
    }

    /** Survivor this duplicate was merged into (V20, ADR 0034); null for a current recommendation. */
    public Long getMergedIntoId() {
        return mergedIntoId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
