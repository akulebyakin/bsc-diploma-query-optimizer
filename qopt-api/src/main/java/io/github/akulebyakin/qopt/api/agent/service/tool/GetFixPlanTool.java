package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.fixplan.service.FixPlanView;
import io.github.akulebyakin.qopt.api.fixplan.service.LiveCheck;
import io.github.akulebyakin.qopt.api.fixplan.service.PlannedFix;
import io.github.akulebyakin.qopt.api.fixplan.service.PullRequestService;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;
import io.github.akulebyakin.qopt.api.security.Action;
import tools.jackson.databind.JsonNode;

/** {@code get_fix_plan} (ADR 0091): the fixes the team chose, with what is left to do for each and how to change the code. */
public class GetFixPlanTool implements AgentTool {

    private final PullRequestService plan;

    public GetFixPlanTool(PullRequestService plan) {
        this.plan = plan;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("get_fix_plan",
                "The fix plan: the fixes the team chose for the next change of the code. Apply those with step "
                        + "CHANGE_CODE (tested on a database copy with a gain), CANNOT_TEST (no test can show the "
                        + "effect) or TEST (not tested yet), run the project's tests, then call mark_code_changed with "
                        + "their fixIds. Leave out NO_EFFECT (the test showed no gain) and TESTING unless the user asks "
                        + "for them; the others are rejected or already in the code. A DONE fix with lostAt worked, but "
                        + "the running code does not have it any more.",
                """
                {"type":"object","properties":{},"additionalProperties":false}""");
    }

    @Override
    public Action action() {
        return Action.VIEW;
    }

    @Override
    public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
        return result(plan.plan(caller.projectId()));
    }

    static ToolResult result(FixPlanView view) {
        List<Map<String, Object>> fixes = new ArrayList<>();
        List<String> refs = new ArrayList<>();
        for (PlannedFix fix : view.fixes()) {
            fixes.add(fix(fix));
            refs.add(fix.suggestion() == null ? "problem:" + fix.problemId()
                    : "suggestion:" + fix.suggestion().summary().id());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("fixes", fixes);
        data.put("howToChangeTheCode", view.instructions() == null ? "No fix waits for a change of the code."
                : view.instructions());
        return new ToolResult(data, refs);
    }

    private static Map<String, Object> held(LiveCheck.Load load) {
        return Map.of("median", load.heldMedianMs(), "max", load.heldMaxMs());
    }

    private static Map<String, Object> fix(PlannedFix fix) {
        Map<String, Object> m = new LinkedHashMap<>();
        SuggestionDetails suggestion = fix.suggestion();
        m.put("fixId", fix.id());
        m.put("step", fix.step().name());
        m.put("title", fix.title());
        m.put("problemId", fix.problemId());
        m.put("suggestionId", suggestion == null ? null : suggestion.summary().id());
        m.put("endpoint", fix.endpoint());
        m.put("placeInCode", fix.placeInCode());
        m.put("line", fix.line());
        m.put("change", fix.change());
        if (suggestion != null) {
            m.put("verdict", suggestion.summary().verdict() == null ? "NOT_TESTED"
                    : suggestion.summary().verdict().name());
            m.put("speedup", suggestion.summary().speedup());
        }
        LiveCheck live = fix.live();
        if (fix.codeChangedAt() != null) {
            m.put("codeChangedAt", fix.codeChangedAt().toString());
            m.put("live", live.result().name());
        }
        if (fix.lostAt() != null) {
            m.put("lostAt", fix.lostAt().toString());
            m.put("queriesPerRequestNow", fix.now().queriesPerRequest());
        }
        m.put("queriesPerRequestBefore", live.before() == null ? null : live.before().queriesPerRequest());
        m.put("queriesPerRequestAfter", live.after() == null ? null : live.after().queriesPerRequest());
        if (live.measure() == LiveCheck.Measure.TIME) {
            m.put("queryMsBefore", live.before() == null ? null : live.before().problemQueryMs());
            m.put("queryMsAfter", live.after() == null ? null : live.after().problemQueryMs());
        }
        if (live.before() != null && live.before().heldMedianMs() != null) {
            m.put("connectionHeldMsBefore", held(live.before()));
            m.put("connectionHeldMsAfter", live.after() == null ? null : held(live.after()));
        }
        return m;
    }
}
