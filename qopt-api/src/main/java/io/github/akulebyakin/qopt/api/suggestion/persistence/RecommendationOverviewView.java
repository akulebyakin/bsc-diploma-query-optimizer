package io.github.akulebyakin.qopt.api.suggestion.persistence;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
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
 * View {@code v_recommendation_overview} (US5.2 list page): each recommendation with its latest verification; who
 * requested it is masked by the database. The suggestion list reads it in one query per page (ADR 0016).
 */
@Entity
@Immutable
@Table(name = "v_recommendation_overview")
public class RecommendationOverviewView {

    @Id
    @Column(name = "recommendation_id")
    private Long recommendationId;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "problem_id")
    private Long problemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "problem_type")
    private ProblemType problemType;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind")
    private RecommendationKind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private RecommendationStatus status;

    @Column(name = "origin")
    private String origin;

    @Column(name = "summary")
    private String summary;

    @Column(name = "verification_run_id")
    private Long verificationRunId;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status")
    private VerificationStatus verificationStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "verdict")
    private VerdictCode verdict;

    @Column(name = "requested_by")
    private String requestedBy;

    @Column(name = "merged_into_id")
    private Long mergedIntoId;

    protected RecommendationOverviewView() {
        // for JPA
    }

    public Long getRecommendationId() {
        return recommendationId;
    }

    public Long getProjectId() {
        return projectId;
    }

    public Long getProblemId() {
        return problemId;
    }

    public ProblemType getProblemType() {
        return problemType;
    }

    public RecommendationKind getKind() {
        return kind;
    }

    public RecommendationStatus getStatus() {
        return status;
    }

    public String getOrigin() {
        return origin;
    }

    public String getSummary() {
        return summary;
    }

    public Long getVerificationRunId() {
        return verificationRunId;
    }

    public VerificationStatus getVerificationStatus() {
        return verificationStatus;
    }

    public VerdictCode getVerdict() {
        return verdict;
    }

    /** Masked name of the user who requested the latest verification, e.g. "D. K.". */
    public String getRequestedBy() {
        return requestedBy;
    }

    /** Survivor this duplicate index recommendation was merged into (V20, ADR 0034); null for a current one. */
    public Long getMergedIntoId() {
        return mergedIntoId;
    }
}
