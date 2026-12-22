package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import tools.jackson.databind.JsonNode;

/** {@code get_suggestion}: one suggested fix with the change to apply (DDL, ORM snippet or rewritten SQL). */
public class GetSuggestionTool implements AssistantTool {

    private final SuggestionService suggestions;
    private final ProblemService problems;

    public GetSuggestionTool(SuggestionService suggestions, ProblemService problems) {
        this.suggestions = suggestions;
        this.problems = problems;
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
    public ToolResult run(JsonNode arguments, ToolContext context) {
        Optional<Long> id = Arguments.id(arguments, "suggestionId");
        if (id.isEmpty()) {
            return ToolResult.error("suggestionId is required; list_suggestions and get_problem list the ids");
        }
        return inProject(id.get(), context).map(GetSuggestionTool::result)
                .orElseGet(() -> ToolResult.error(ProjectScope.unknown("suggestion", id.get())));
    }

    /** The suggestion if its problem is in the conversation's project; one of another project reads as unknown. */
    private Optional<SuggestionDetails> inProject(long suggestionId, ToolContext context) {
        SuggestionDetails details;
        try {
            details = suggestions.getSuggestion(suggestionId);
        } catch (ApiException e) {
            if (e.code() == ErrorCode.NOT_FOUND) {
                return Optional.empty();
            }
            throw e;
        }
        return ProjectScope.problem(problems, details.summary().problemId(), context).map(p -> details);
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
