package io.github.akulebyakin.qopt.api.agent.service.tool;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.AssistantTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolContext;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.security.Action;
import tools.jackson.databind.JsonNode;

/** A read-only tool of the chat assistant (ADR 0046) offered unchanged to agents, in the key's project. */
public class AssistantToolAdapter implements AgentTool {

    private final AssistantTool tool;

    public AssistantToolAdapter(AssistantTool tool) {
        this.tool = tool;
    }

    @Override
    public ToolSpec spec() {
        ToolSpec spec = tool.spec();
        return new ToolSpec(spec.name(), spec.description().replace("this conversation", "this project"),
                spec.parametersSchema());
    }

    @Override
    public Action action() {
        return Action.VIEW;
    }

    @Override
    public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
        return tool.run(arguments, new ToolContext(caller.projectId(), null));
    }
}
