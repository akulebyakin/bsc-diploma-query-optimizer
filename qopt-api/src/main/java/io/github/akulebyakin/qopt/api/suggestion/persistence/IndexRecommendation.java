package io.github.akulebyakin.qopt.api.suggestion.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;

/** Table {@code index_recommendation}: a {@code CREATE INDEX} proposal (US3.1), kind {@code CREATE_INDEX}. */
@Entity
@Table(name = "index_recommendation")
@PrimaryKeyJoinColumn(name = "recommendation_id")
@DiscriminatorValue("CREATE_INDEX")
public class IndexRecommendation extends RecommendationEntity {

    @Column(name = "table_schema", nullable = false, length = 63, updatable = false)
    private String tableSchema;

    @Column(name = "table_name", nullable = false, length = 63, updatable = false)
    private String tableName;

    @Column(name = "index_ddl", nullable = false, updatable = false)
    private String indexDdl;

    protected IndexRecommendation() {
        // for JPA
    }

    public String getTableSchema() {
        return tableSchema;
    }

    public String getTableName() {
        return tableName;
    }

    public String getIndexDdl() {
        return indexDdl;
    }
}
