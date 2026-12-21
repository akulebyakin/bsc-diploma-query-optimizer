package io.github.akulebyakin.qopt.api.agent.service;

import java.util.Set;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

/**
 * The caller of the MCP endpoint: an accepted agent key with its owner's current roles (ADR 0063).
 *
 * @param roles the owner's roles at this request; a deactivated owner has none and is refused before
 */
public record AgentPrincipal(long keyId, long userId, long projectId, AgentScope scope, Set<PlatformRole> roles) {

    public AgentPrincipal {
        roles = Set.copyOf(roles);
    }
}
