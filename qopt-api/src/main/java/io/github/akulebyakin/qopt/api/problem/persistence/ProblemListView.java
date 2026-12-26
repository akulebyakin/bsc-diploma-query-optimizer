package io.github.akulebyakin.qopt.api.problem.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * View {@code v_problem_list} (US5.1): each problem with the metrics of the latest run that found it and its rank
 * inside the endpoint. The problem list reads it in one query per page (ADR 0016).
 */
@Entity
@Immutable
@Table(name = "v_problem_list")
public class ProblemListView {

    @Id
    @Column(name = "problem_id")
    private Long problemId;

    @Column(name = "project_id")
    private Long projectId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type")
    private ProblemType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ProblemStatus status;

    @Column(name = "endpoint")
    private String endpoint;

    @Column(name = "statement_sql")
    private String statementSql;

    @Column(name = "class_name")
    private String className;

    @Column(name = "method_name")
    private String methodName;

    @Column(name = "line_number")
    private Integer lineNumber;

    @Column(name = "last_run_id")
    private Long lastRunId;

    @Column(name = "calls")
    private Long calls;

    @Column(name = "total_duration_ns")
    private Long totalDurationNs;

    @Column(name = "share_of_endpoint_time")
    private Double shareOfEndpointTime;

    @Column(name = "rank_in_endpoint")
    private Long rankInEndpoint;

    @Column(name = "first_detected_at")
    private Instant firstDetectedAt;

    @Column(name = "last_detected_at")
    private Instant lastDetectedAt;

    /** The finding closest to the cause of the same query or missing index (ADR 0085); its own id for the lead. */
    @Column(name = "lead_problem_id")
    private Long leadProblemId;

    /** What the finding is about (association, collection, index or table), from the facts of the latest run. */
    @Column(name = "subject")
    private String subject;

    protected ProblemListView() {
        // for JPA
    }

    public Long getProblemId() {
        return problemId;
    }

    public Long getProjectId() {
        return projectId;
    }

    public ProblemType getType() {
        return type;
    }

    public ProblemStatus getStatus() {
        return status;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public String getStatementSql() {
        return statementSql;
    }

    public String getClassName() {
        return className;
    }

    public String getMethodName() {
        return methodName;
    }

    public Integer getLineNumber() {
        return lineNumber;
    }

    public Long getLastRunId() {
        return lastRunId;
    }

    public Long getCalls() {
        return calls;
    }

    public Long getTotalDurationNs() {
        return totalDurationNs;
    }

    public Double getShareOfEndpointTime() {
        return shareOfEndpointTime;
    }

    public Long getRankInEndpoint() {
        return rankInEndpoint;
    }

    public Long getLeadProblemId() {
        return leadProblemId;
    }

    public String getSubject() {
        return subject;
    }

    public Instant getFirstDetectedAt() {
        return firstDetectedAt;
    }

    public Instant getLastDetectedAt() {
        return lastDetectedAt;
    }
}
