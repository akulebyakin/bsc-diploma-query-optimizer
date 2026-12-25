package io.github.akulebyakin.qopt.api.problem.web;

import java.util.List;

import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails;
import io.github.akulebyakin.qopt.api.problem.service.ProblemItem;
import io.github.akulebyakin.qopt.api.problem.service.ProblemPage;
import io.github.akulebyakin.qopt.api.problem.web.dto.FullScanEvidence;
import io.github.akulebyakin.qopt.api.problem.web.dto.NPlusOneEvidence;
import io.github.akulebyakin.qopt.api.PageInfo;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemDetail;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemFact;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemList;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemSummary;
import io.github.akulebyakin.qopt.api.problem.web.dto.RelatedProblem;
import io.github.akulebyakin.qopt.api.problem.web.dto.TraceComparison;
import io.github.akulebyakin.qopt.api.problem.web.dto.TraceMeasure;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.Suggestion;

/** Maps service records of the problem feature to the contract's DTOs (hand-written, ADR 0021). */
final class ProblemMapper {

    private ProblemMapper() {
    }

    static ProblemList toList(ProblemPage page) {
        return new ProblemList(page.items().stream().map(ProblemMapper::toSummary).toList(), page.hasQueries(),
                page.fullScanSkipped(), new PageInfo(page.number(), page.size(), page.totalElements(),
                        page.totalPages()));
    }

    static ProblemSummary toSummary(ProblemItem item) {
        return new ProblemSummary(item.id(), item.type(), item.status(), item.title(), item.summary(), item.endpoint(),
                item.placeInCode(), item.calls(), item.shareOfTime(), item.totalDurationMs(), item.lastDetectedAt(),
                item.leadProblemId(), item.activity());
    }

    /** The problem with the suggestions the suggestion feature mapped. */
    static ProblemDetail toDetail(ProblemDetails details, List<Suggestion> suggestions) {
        ProblemItem item = details.summary();
        return new ProblemDetail(item.id(), item.type(), item.status(), item.title(), item.summary(), item.endpoint(),
                item.placeInCode(), item.calls(), item.shareOfTime(), item.totalDurationMs(), item.lastDetectedAt(),
                item.leadProblemId(), item.activity(), details.projectId(), details.query(), details.readQuery(), details.callPath(),
                toEvidence(details.nPlusOne()), toEvidence(details.fullScan()),
                details.facts().stream().map(f -> new ProblemFact(f.name(), f.label(), f.value(), f.unit())).toList(),
                suggestions,
                noSuggestionReason(details, suggestions), details.sameQuery().stream()
                        .map(r -> new RelatedProblem(r.id(), r.type(), r.title(), r.likelyCause())).toList(), toTrace(details.trace()));
    }

    static TraceComparison toTrace(ProblemDetails.Trace trace) {
        return trace == null ? null : new TraceComparison(toMeasure(trace.before()), toMeasure(trace.after()),
                trace.change());
    }

    static TraceMeasure toMeasure(ProblemDetails.Measure m) {
        return m == null ? null : new TraceMeasure(m.analysisRunId(), m.measuredAt(), m.requests(),
                m.executionsPerRequest(), m.statementsPerRequest(), m.maxBatchSize());
    }

    static NPlusOneEvidence toEvidence(ProblemDetails.NPlusOneFacts facts) {
        return facts == null ? null : new NPlusOneEvidence(facts.repeated(), facts.queriesInRequest(),
                facts.threshold(), facts.affectedRequests(), facts.sequence());
    }

    /** The analysis' reason of the latest detection, only while the problem has no suggestion (V21). */
    static String noSuggestionReason(ProblemDetails details, List<Suggestion> suggestions) {
        if (!suggestions.isEmpty()) {
            return null;
        }
        return details.fullScan() != null ? details.fullScan().noSuggestionReason()
                : details.fact(ProblemDetails.NO_SUGGESTION_REASON);
    }

    static FullScanEvidence toEvidence(ProblemDetails.FullScanFacts facts) {
        return facts == null ? null : new FullScanEvidence(facts.table(), facts.tableRows(), facts.planRows(),
                facts.filter(), null);
    }
}
