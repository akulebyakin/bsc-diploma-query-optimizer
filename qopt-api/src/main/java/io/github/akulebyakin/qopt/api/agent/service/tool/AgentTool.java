package io.github.akulebyakin.qopt.api.agent.service.tool;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.security.Action;
import tools.jackson.databind.JsonNode;

/**
 * A tool of the MCP endpoint (ADR 0063). It runs in the key's project only, as the key's owner. A tool whose
 * {@link #action} is not {@link Action#VIEW} changes the platform and needs a key with scope {@code VERIFY}.
 */
public interface AgentTool {

    ToolSpec spec();

    /** The action of the role matrix the owner must be allowed. */
    Action action();

    /**
     * @param arguments the agent's arguments, an object; not trusted
     * @return the result; a refusal (unknown id, other project, bad argument) is a result with {@code error}
     */
    ToolResult run(JsonNode arguments, AgentPrincipal caller);

    default String name() {
        return spec().name();
    }

    default boolean changesData() {
        return action() != Action.VIEW;
    }
}
