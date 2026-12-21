package io.github.akulebyakin.qopt.api.agent.service;

import java.time.Instant;

/** An agent key of the signed-in user, without the key (ADR 0063). */
public record AgentKeyView(long id, String name, long projectId, String projectName, AgentScope scope, String hint,
        Instant createdAt, Instant expiresAt, Instant lastUsedAt, Instant revokedAt, Status status) {

    /** ACTIVE until it expires or is revoked. */
    public enum Status { ACTIVE, EXPIRED, REVOKED }
}
