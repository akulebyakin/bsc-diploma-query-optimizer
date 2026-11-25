package io.github.akulebyakin.qopt.api.suggestion.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;

/** Table {@code rewrite_recommendation}: a query rewrite proposal (US3.3, US3.4), kind {@code QUERY_REWRITE}. */
@Entity
@Table(name = "rewrite_recommendation")
@PrimaryKeyJoinColumn(name = "recommendation_id")
@DiscriminatorValue("QUERY_REWRITE")
public class RewriteRecommendation extends RecommendationEntity {

    @Column(name = "rewritten_sql", nullable = false, updatable = false)
    private String rewrittenSql;

    @Column(name = "explanation", updatable = false)
    private String explanation;

    protected RewriteRecommendation() {
        // for JPA
    }

    public String getRewrittenSql() {
        return rewrittenSql;
    }

    public String getExplanation() {
        return explanation;
    }
}
