package io.github.akulebyakin.qopt.api.suggestion.persistence;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The status of a recommendation, the only column a decision changes (operation {@code decide}). Mapped on the root
 * table {@code recommendation} without the kind tables, so that {@code PESSIMISTIC_WRITE} locks only this row
 * ({@code SELECT ... FOR NO KEY UPDATE}): the kind tables are evidence that this service may read but not update, and
 * a row lock needs the {@code UPDATE} privilege. {@link RecommendationEntity} reads the same row with its kind.
 */
@Entity
@Table(name = "recommendation")
public class RecommendationStatusEntity {

    @Id
    @Column(name = "id")
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RecommendationStatus status;

    @Column(name = "merged_into_id", insertable = false, updatable = false)
    private Long mergedIntoId;

    protected RecommendationStatusEntity() {
        // for JPA
    }

    public Long getId() {
        return id;
    }

    public RecommendationStatus getStatus() {
        return status;
    }

    /** Survivor this duplicate was merged into (V20, ADR 0034); null for a current recommendation. */
    public Long getMergedIntoId() {
        return mergedIntoId;
    }

    /**
     * Sets a new status. The database checks the transition and writes the history row when the change is flushed
     * (triggers {@code recommendation_status_check} and {@code recommendation_status_history_upd}).
     */
    public void changeStatus(RecommendationStatus newStatus) {
        this.status = newStatus;
    }
}
