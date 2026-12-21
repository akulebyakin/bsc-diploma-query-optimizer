package io.github.akulebyakin.qopt.api.agent.service;

/** A created agent key: the only time the plain key leaves the platform (ADR 0063). */
public record NewAgentKey(AgentKeyView key, String agentKey) {
}
