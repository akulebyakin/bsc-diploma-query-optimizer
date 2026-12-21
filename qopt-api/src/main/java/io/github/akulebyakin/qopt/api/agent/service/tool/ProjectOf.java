package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.agent.persistence.AgentKeyRepository;

/** The project an object belongs to, so that a tool stays inside the key's project (ADR 0063). */
public class ProjectOf {

    private final AgentKeyRepository reads;

    public ProjectOf(AgentKeyRepository reads) {
        this.reads = reads;
    }

    public Optional<Long> suggestion(long id) {
        return reads.projectOfSuggestion(id);
    }

    public Optional<Long> verification(long id) {
        return reads.projectOfVerification(id);
    }
}
