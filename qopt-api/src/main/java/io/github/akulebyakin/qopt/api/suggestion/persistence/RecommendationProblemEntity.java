package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Table {@code recommendation_problem} (V20, ADR 0034): a further problem that one recommendation addresses besides
 * its primary problem. Written by the worker; the API only reads it.
 */
@Entity
@Immutable
@Table(name = "recommendation_problem")
public class RecommendationProblemEntity {

    @EmbeddedId
    private Key id;

    protected RecommendationProblemEntity() {
        // for JPA
    }

    public Key getId() {
        return id;
    }

    /** Primary key: the recommendation and the linked problem. */
    @Embeddable
    public record Key(@Column(name = "recommendation_id") Long recommendationId,
            @Column(name = "problem_id") Long problemId) implements Serializable {
    }
}
