package io.github.akulebyakin.qopt.api.suggestion.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;

/** Table {@code batch_write_recommendation}: send one request's single-row INSERTs as one JDBC batch (ADR 0066). */
@Entity
@Table(name = "batch_write_recommendation")
@PrimaryKeyJoinColumn(name = "recommendation_id")
@DiscriminatorValue("BATCH_WRITE")
public class BatchWriteRecommendation extends RecommendationEntity {

    @Column(name = "batch_rows", nullable = false, updatable = false)
    private int batchRows;

    protected BatchWriteRecommendation() {
        // for JPA
    }

    public int getBatchRows() {
        return batchRows;
    }
}
