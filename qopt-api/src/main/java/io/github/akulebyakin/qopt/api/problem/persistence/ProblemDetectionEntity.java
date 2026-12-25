package io.github.akulebyakin.qopt.api.problem.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Table {@code problem_detection}: which analysis run found a problem, with the measured load. Written by the worker,
 * read-only here; {@code project_id} is the second column of the composite foreign keys, mapped read-only (ADR 0016).
 */
@Entity
@Immutable
@Table(name = "problem_detection")
public class ProblemDetectionEntity {

    @EmbeddedId
    private ProblemDetectionId id;

    @MapsId("problemId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "problem_id")
    private ProblemEntity problem;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "calls", nullable = false)
    private long calls;

    @Column(name = "total_duration_ns", nullable = false)
    private long totalDurationNs;

    /** Null when nothing measured the share (ADR 0074). */
    @Column(name = "share_of_endpoint_time")
    private Double shareOfEndpointTime;

    protected ProblemDetectionEntity() {
        // for JPA
    }

    public ProblemDetectionId getId() {
        return id;
    }

    public ProblemEntity getProblem() {
        return problem;
    }

    public Long getProjectId() {
        return projectId;
    }

    public long getCalls() {
        return calls;
    }

    public long getTotalDurationNs() {
        return totalDurationNs;
    }

    public Double getShareOfEndpointTime() {
        return shareOfEndpointTime;
    }
}
