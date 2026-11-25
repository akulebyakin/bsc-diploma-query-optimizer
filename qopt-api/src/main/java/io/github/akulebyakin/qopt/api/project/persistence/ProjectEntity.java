package io.github.akulebyakin.qopt.api.project.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code project}: a connected application. Only the SHA-256 digest of the access key and its last four
 * characters are stored (ADR 0007). {@code updated_at} is set by a trigger.
 */
@Entity
@Table(name = "project")
public class ProjectEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "token_sha256", nullable = false)
    private byte[] tokenSha256;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "token_hint", length = 4)
    private String tokenHint;

    @Column(name = "token_created_at", nullable = false)
    private Instant tokenCreatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private UserAccountEntity createdBy;

    @Generated(event = EventType.INSERT)
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private Instant updatedAt;

    protected ProjectEntity() {
        // for JPA
    }

    /** New project with the digest and hint of its first access key; see {@link ProjectReads#newProject}. */
    ProjectEntity(String name, byte[] tokenSha256, String tokenHint, Instant tokenCreatedAt,
            UserAccountEntity createdBy) {
        this.name = name;
        this.tokenSha256 = tokenSha256.clone();
        this.tokenHint = tokenHint;
        this.tokenCreatedAt = tokenCreatedAt;
        this.createdBy = createdBy;
    }

    /** Replaces the access key (C-02): the old digest is overwritten, so the old key stops working at once. */
    public void replaceKey(byte[] newTokenSha256, String newTokenHint, Instant createdAt) {
        this.tokenSha256 = newTokenSha256.clone();
        this.tokenHint = newTokenHint;
        this.tokenCreatedAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    /** SHA-256 digest of the current access key (a copy). */
    public byte[] getTokenSha256() {
        return tokenSha256 == null ? null : tokenSha256.clone();
    }

    public String getTokenHint() {
        return tokenHint;
    }

    public Instant getTokenCreatedAt() {
        return tokenCreatedAt;
    }

    public UserAccountEntity getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
