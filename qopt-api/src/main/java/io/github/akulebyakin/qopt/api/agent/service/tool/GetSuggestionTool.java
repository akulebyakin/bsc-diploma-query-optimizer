package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import tools.jackson.databind.JsonNode;

/** {@code get_suggestion}: one suggested fix with the change to apply (DDL, ORM snippet or rewritten SQL). */
public class GetSuggestionTool implements AgentTool {

    private final SuggestionService suggestions;
    private final ProjectOf projectOf;

    public GetSuggestionTool(SuggestionService suggestions, ProjectOf projectOf) {
        this.suggestions = suggestions;
        this.projectOf = projectOf;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("get_suggestion",
                "Get one suggested fix of this project with the exact change to apply (index DDL, ORM fetch "
                        + "snippet or rewritten SQL), its diff, the expected effect, its status and latest verdict. "
                        + "A fix is proven faster only with the verdict IMPROVES.",
                """
                {"type":"object","properties":{
                  "suggestionId":{"type":"integer","minimum":1}
                },"required":["suggestionId"],"additionalProperties":false}""");
    }

    @Override
    public Action action() {
        return Action.VIEW;
    }

    @Override
    public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
        Long id = InProject.id(arguments, "suggestionId").orElse(null);
        if (id == null) {
            return ToolResult.error(InProject.missing("suggestionId"));
        }
        if (!InProject.owns(caller, projectOf.suggestion(id))) {
            return ToolResult.error(InProject.unknown("suggestion", id));
        }
        return result(suggestions.getSuggestion(id));
    }

    private static ToolResult result(SuggestionDetails d) {
        SuggestionItem s = d.summary();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("suggestionId", s.id());
        m.put("problemId", s.problemId());
        m.put("problemTitle", s.problemTitle());
        m.put("problemIds", s.problemIds());
        m.put("kind", s.kind().name());
        m.put("status", s.status().name());
        m.put("title", s.title());
        m.put("change", d.change());
        m.put("diff", d.diff());
        m.put("expectedEffect", d.expectedEffect());
        m.put("changesData", d.changesData());
        m.put("latestVerdict", s.verdict() == null ? "NOT_TESTED" : s.verdict().name());
        m.put("speedup", s.speedup());
        m.put("lastVerificationId", s.lastVerificationId());
        m.put("runningVerificationId", d.runningVerificationId());
        m.put("mergedIntoId", s.mergedIntoId());
        return new ToolResult(m, List.of("suggestion:" + s.id()));
    }
}
