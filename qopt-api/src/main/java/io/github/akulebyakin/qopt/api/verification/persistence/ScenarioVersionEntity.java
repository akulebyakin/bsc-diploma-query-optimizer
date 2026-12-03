package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;
import java.util.Map;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code scenario_version} (V23, ADR 0042): a stored version of the verification scenario of one suggestion.
 * Append-only: the API may insert and read it, never change it.
 */
@Entity
@Immutable
@Table(name = "scenario_version")
public class ScenarioVersionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private long projectId;

    @Column(name = "recommendation_id", nullable = false)
    private long recommendationId;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "name", length = 200)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "document", nullable = false)
    private Map<String, Object> document;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "document_sha256", nullable = false, length = 64)
    private String documentSha256;

    @Column(name = "created_by_user_id")
    private Long createdByUserId;

    @Generated(event = EventType.INSERT)
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected ScenarioVersionEntity() {
        // for JPA
    }

    public ScenarioVersionEntity(long projectId, long recommendationId, int version, String name,
            Map<String, Object> document, String documentSha256, Long createdByUserId) {
        this.projectId = projectId;
        this.recommendationId = recommendationId;
        this.version = version;
        this.name = name;
        this.document = document;
        this.documentSha256 = documentSha256;
        this.createdByUserId = createdByUserId;
    }

    public Long getId() {
        return id;
    }

    public long getProjectId() {
        return projectId;
    }

    public long getRecommendationId() {
        return recommendationId;
    }

    public int getVersion() {
        return version;
    }

    public String getName() {
        return name;
    }

    public Map<String, Object> getDocument() {
        return document;
    }

    public String getDocumentSha256() {
        return documentSha256;
    }

    public Long getCreatedByUserId() {
        return createdByUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
