package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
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

/**
 * Table {@code recommendation_status_history}: append-only history of status changes, written only by a trigger that
 * reads {@code qopt.current_user_id} and {@code qopt.status_reason}; mapped read-only (ADR 0016).
 */
@Entity
@Immutable
@Table(name = "recommendation_status_history")
public class StatusHistoryEntity {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recommendation_id", nullable = false)
    private RecommendationEntity recommendation;

    @Enumerated(EnumType.STRING)
    @Column(name = "old_status", length = 20)
    private RecommendationStatus oldStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, length = 20)
    private RecommendationStatus newStatus;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "changed_by_user_id")
    private UserAccountEntity changedBy;

    @Column(name = "reason")
    private String reason;

    protected StatusHistoryEntity() {
        // for JPA
    }

    public Long getId() {
        return id;
    }

    public RecommendationEntity getRecommendation() {
        return recommendation;
    }

    /** Status before the change; null for the first row. */
    public RecommendationStatus getOldStatus() {
        return oldStatus;
    }

    public RecommendationStatus getNewStatus() {
        return newStatus;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public UserAccountEntity getChangedBy() {
        return changedBy;
    }

    public String getReason() {
        return reason;
    }
}
