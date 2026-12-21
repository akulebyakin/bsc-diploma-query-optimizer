package io.github.akulebyakin.qopt.api.agent.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code agent_key} (migration V28, ADR 0063): a personal key of an AI agent for one project. Only the SHA-256
 * digest and the last four characters of the key are stored; a key is revoked, never deleted. The role
 * {@code svc_api} may update only {@code revoked_at} and {@code last_used_at}.
 */
@Entity
@Table(name = "agent_key")
public class AgentKeyEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private long userId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private long projectId;

    @Column(name = "name", nullable = false, length = 100, updatable = false)
    private String name;

    @Column(name = "scope", nullable = false, length = 20, updatable = false)
    private String scope;

    @Column(name = "key_sha256", nullable = false, updatable = false)
    private byte[] keySha256;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "key_hint", nullable = false, length = 4, updatable = false)
    private String keyHint;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "last_used_at", insertable = false)
    private Instant lastUsedAt;

    @Column(name = "revoked_at", insertable = false)
    private Instant revokedAt;

    protected AgentKeyEntity() {
        // for JPA
    }

    public AgentKeyEntity(long userId, long projectId, String name, String scope, byte[] keySha256, String keyHint,
            Instant createdAt, Instant expiresAt) {
        this.userId = userId;
        this.projectId = projectId;
        this.name = name;
        this.scope = scope;
        this.keySha256 = keySha256.clone();
        this.keyHint = keyHint;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public long getUserId() {
        return userId;
    }

    public long getProjectId() {
        return projectId;
    }

    public String getName() {
        return name;
    }

    public String getScope() {
        return scope;
    }

    public String getKeyHint() {
        return keyHint;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void revoke(Instant at) {
        if (revokedAt == null) {
            revokedAt = at;
        }
    }

    public void markUsed(Instant at) {
        lastUsedAt = at;
    }
}
