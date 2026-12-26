package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.LinkedHashSet;
import java.util.Set;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.fixplan.service.FixPlanService;
import io.github.akulebyakin.qopt.api.security.Action;
import tools.jackson.databind.JsonNode;

/**
 * {@code mark_code_changed} (ADR 0091): the agent says which accepted fixes are in the code now, as the button "Code is
 * changed" does; the platform then compares the next requests with the earlier ones.
 */
public class MarkCodeChangedTool implements AgentTool {

    static final int MAX_FIXES = 100;

    private final FixPlanService plan;

    public MarkCodeChangedTool(FixPlanService plan) {
        this.plan = plan;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("mark_code_changed",
                "Tell the platform that fixes of the fix plan are now in the code and the tests pass. It then "
                        + "measures the next requests of the restarted application. Only for fixes you really applied.",
                """
                {"type":"object","properties":{
                  "suggestionIds":{"type":"array","items":{"type":"integer","minimum":1},"minItems":1,"maxItems":100}
                },"required":["suggestionIds"],"additionalProperties":false}""");
    }

    @Override
    public Action action() {
        return Action.EDIT_FIX_PLAN;
    }

    @Override
    public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
        Set<Long> ids = new LinkedHashSet<>();
        for (JsonNode id : arguments.path("suggestionIds")) {
            if (!id.isIntegralNumber() || id.asLong() <= 0) {
                return ToolResult.error("suggestionIds must be positive integers");
            }
            ids.add(id.asLong());
        }
        if (ids.isEmpty() || ids.size() > MAX_FIXES) {
            return ToolResult.error("argument suggestionIds (1 to " + MAX_FIXES + " ids) is required");
        }
        return GetFixPlanTool.result(plan.codeChanged(caller.projectId(), ids));
    }
}
