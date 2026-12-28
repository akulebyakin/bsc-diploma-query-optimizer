package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import tools.jackson.databind.JsonNode;

/**
 * {@code get_problem}: one problem with its evidence: the statement with placeholders (never values), the place in
 * code (the call path the collector recorded), N+1 or full-scan facts with the analysis' reason for proposing no index
 * (ADR 0040), the facts of a check of the catalog (ADR 0050), and the suggestions with their latest verdict.
 */
public class GetProblemTool implements AssistantTool {

    private final ProblemService problems;
    private final SuggestionService suggestions;

    public GetProblemTool(ProblemService problems, SuggestionService suggestions) {
        this.problems = problems;
        this.suggestions = suggestions;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("get_problem",
                "Get one problem of this project with its evidence: the SQL statement with placeholders, the place "
                        + "in code, N+1 or full-scan numbers, why no index was proposed, the facts of the other checks, and its "
                        + "suggestions with "
                        + "their latest verification verdict; status WONT_FIX = the team decided not to fix it, with "
                        + "wontFixReason. Omit problemId for the problem this conversation is "
                        + "about.",
                """
                {"type":"object","properties":{
                  "problemId":{"type":"integer","minimum":1,"description":"problem id; default the pinned problem"}
                },"additionalProperties":false}""");
    }

    @Override
    public ToolResult run(JsonNode arguments, ToolContext context) {
        Optional<Long> id = Arguments.id(arguments, "problemId").or(() -> Optional.ofNullable(context.pinnedProblemId()));
        if (id.isEmpty()) {
            return ToolResult.error("problemId is required: this conversation is not about one problem; call "
                    + "list_problems first");
        }
        Optional<ProblemDetails> found = ProjectScope.problem(problems, id.get(), context);
        if (found.isEmpty()) {
            return ToolResult.error(ProjectScope.unknown("problem", id.get()));
        }
        ProblemDetails p = found.get();
        List<String> refs = new ArrayList<>();
        refs.add("problem:" + p.summary().id());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("problemId", p.summary().id());
        data.put("type", p.summary().type().name());
        data.put("status", p.summary().status().name());
        if (p.summary().wontFix() != null) {
            data.put("wontFixReason", p.summary().wontFix().reason());
        }
        data.put("title", p.summary().title());
        data.put("endpoint", p.summary().endpoint());
        data.put("callPath", p.callPath());
        data.put("statementWithPlaceholders", p.ownQuery());
        data.put("readQuery", p.readQuery());
        data.put("calls", p.summary().calls());
        data.put("shareOfEndpointTime", ListProblemsTool.share(p.summary().shareOfTime()));
        if (p.nPlusOne() != null) {
            Map<String, Object> n = new LinkedHashMap<>();
            n.put("repeatedQueriesInOneRequest", p.nPlusOne().repeated());
            n.put("queriesInSampleRequest", p.nPlusOne().queriesInRequest());
            n.put("detectionThreshold", p.nPlusOne().threshold());
            n.put("affectedRequests", p.nPlusOne().affectedRequests());
            data.put("nPlusOne", n);
        }
        if (p.fullScan() != null) {
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("table", p.fullScan().table());
            f.put("tableRowsEstimate", p.fullScan().tableRows());
            f.put("rowsReturnedEstimate", p.fullScan().planRows());
            f.put("scanFilter", p.fullScan().filter());
            f.put("noSuggestionReason", p.fullScan().noSuggestionReason());
            data.put("fullScan", f);
        }
        if (!p.facts().isEmpty()) {
            // checks of the catalog (ADR 0050): label and value, in the order the analysis stored them
            Map<String, Object> facts = new LinkedHashMap<>();
            p.facts().forEach(fact -> facts.put(fact.label(), fact.unit() == null ? fact.value()
                    : fact.value() + " " + fact.unit()));
            data.put("facts", facts);
        }
        if (!p.sameQuery().isEmpty()) {
            data.put("sameCause", p.sameQuery().stream().map(r -> Map.of("problemId", r.id(), "title", r.title(),
                    "likelyCause", r.likelyCause())).toList());
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (SuggestionDetails s : suggestions.suggestionsOfProblem(p.summary().id())) {
            list.add(SuggestionFacts.of(s.summary(), s.change()));
            refs.add("suggestion:" + s.summary().id());
        }
        data.put("suggestions", list);
        return new ToolResult(data, refs);
    }

    /** Shared shape of a suggestion in tool results. */
    static final class SuggestionFacts {

        private SuggestionFacts() {
        }

        static Map<String, Object> of(SuggestionItem s, String change) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("suggestionId", s.id());
            m.put("kind", s.kind().name());
            m.put("status", s.status().name());
            m.put("title", s.title());
            if (change != null) {
                m.put("change", change);
            }
            m.put("latestVerdict", s.verdict() == null ? "NOT_TESTED" : s.verdict().name());
            m.put("speedup", s.speedup());
            m.put("lastVerificationId", s.lastVerificationId());
            return m;
        }
    }
}
