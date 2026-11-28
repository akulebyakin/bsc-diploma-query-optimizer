package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.util.List;

import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Table {@code orm_fix_recommendation}: a fix for an N+1 problem (US3.2), kind {@code N_PLUS_ONE_FIX}. */
@Entity
@Table(name = "orm_fix_recommendation")
@PrimaryKeyJoinColumn(name = "recommendation_id")
@DiscriminatorValue("N_PLUS_ONE_FIX")
public class OrmFixRecommendation extends RecommendationEntity {

    @Column(name = "association", length = 300, updatable = false)
    private String association;

    @Column(name = "parent_table", length = 63, updatable = false)
    private String parentTable;

    @Column(name = "child_table", nullable = false, length = 63, updatable = false)
    private String childTable;

    @Column(name = "fk_column", nullable = false, length = 63, updatable = false)
    private String fkColumn;

    @Column(name = "batch_size", updatable = false)
    private Integer batchSize;

    @Column(name = "after_sql_template", updatable = false)
    private String afterSqlTemplate;

    @Column(name = "after_sql_note", updatable = false)
    private String afterSqlNote;

    @Column(name = "supporting_index_ddl", updatable = false)
    private String supportingIndexDdl;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "orm_changes", nullable = false, updatable = false)
    private List<OrmChange> ormChanges;

    protected OrmFixRecommendation() {
        // for JPA
    }

    public String getAssociation() {
        return association;
    }

    public String getParentTable() {
        return parentTable;
    }

    public String getChildTable() {
        return childTable;
    }

    public String getFkColumn() {
        return fkColumn;
    }

    public Integer getBatchSize() {
        return batchSize;
    }

    public String getAfterSqlTemplate() {
        return afterSqlTemplate;
    }

    public String getAfterSqlNote() {
        return afterSqlNote;
    }

    public String getSupportingIndexDdl() {
        return supportingIndexDdl;
    }

    public List<OrmChange> getOrmChanges() {
        return ormChanges == null ? List.of() : List.copyOf(ormChanges);
    }
}
