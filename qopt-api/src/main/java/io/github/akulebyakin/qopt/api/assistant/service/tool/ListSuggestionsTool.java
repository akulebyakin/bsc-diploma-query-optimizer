package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionPage;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import tools.jackson.databind.JsonNode;

/** {@code list_suggestions}: suggestions of the conversation's project with their latest verdict. */
public class ListSuggestionsTool implements AssistantTool {

    private final SuggestionService suggestions;

    public ListSuggestionsTool(SuggestionService suggestions) {
        this.suggestions = suggestions;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("list_suggestions",
                "List the suggested fixes (index, N+1 batch fix, query rewrite) of this project with their status "
                        + "and the verdict of their latest verification (IMPROVES, NEUTRAL, DEGRADES, INCONCLUSIVE or "
                        + "NOT_TESTED).",
                """
                {"type":"object","properties":{
                  "status":{"type":"string","enum":["UNVERIFIED","VERIFIED","ACCEPTED","REJECTED"]},
                  "limit":{"type":"integer","minimum":1,"maximum":20,"description":"at most this many, default 10"}
                },"additionalProperties":false}""");
    }

    @Override
    public ToolResult run(JsonNode arguments, ToolContext context) {
        RecommendationStatus status = Arguments.text(arguments, "status").flatMap(ListSuggestionsTool::status)
                .orElse(null);
        SuggestionPage page = suggestions.listSuggestions(context.projectId(), status, null, null, 0,
                Arguments.limit(arguments, ListProblemsTool.DEFAULT_LIMIT, ListProblemsTool.MAX_LIMIT));
        List<Map<String, Object>> items = new ArrayList<>();
        List<String> refs = new ArrayList<>();
        for (SuggestionItem s : page.items()) {
            Map<String, Object> m = GetProblemTool.SuggestionFacts.of(s, null);
            m.put("problemIds", s.problemIds());
            items.add(m);
            refs.add("suggestion:" + s.id());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("totalSuggestions", page.totalElements());
        data.put("suggestions", items);
        return new ToolResult(data, refs);
    }

    private static Optional<RecommendationStatus> status(String value) {
        try {
            return Optional.of(RecommendationStatus.valueOf(value));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
