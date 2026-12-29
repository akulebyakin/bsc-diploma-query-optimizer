package io.github.akulebyakin.qopt.api.problem.web;

import java.util.Comparator;
import java.util.List;

import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails;
import io.github.akulebyakin.qopt.api.problem.service.ProblemItem;
import io.github.akulebyakin.qopt.api.problem.service.ProblemPage;
import io.github.akulebyakin.qopt.api.problem.service.ProblemTexts;
import io.github.akulebyakin.qopt.api.problem.web.dto.FullScanEvidence;
import io.github.akulebyakin.qopt.api.problem.web.dto.NPlusOneEvidence;
import io.github.akulebyakin.qopt.api.PageInfo;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemDetail;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemFact;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemList;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemMeasure;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemSummary;
import io.github.akulebyakin.qopt.api.problem.web.dto.RelatedProblem;
import io.github.akulebyakin.qopt.api.problem.web.dto.TopQuery;
import io.github.akulebyakin.qopt.api.problem.web.dto.TraceComparison;
import io.github.akulebyakin.qopt.api.problem.web.dto.TraceMeasure;
import io.github.akulebyakin.qopt.api.problem.web.dto.WontFix;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.api.suggestion.web.SuggestionMapper;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.Suggestion;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

/** Maps service records of the problem feature to the contract's DTOs (hand-written, ADR 0021). */
final class ProblemMapper {

    /** Proven faster first, then not tested, then the rest; the larger speedup, then the older suggestion. */
    private static final Comparator<SuggestionItem> BEST_FIRST = Comparator
            .comparingInt((SuggestionItem s) -> s.verdict() == VerdictCode.IMPROVES ? 0 : s.verdict() == null ? 1 : 2)
            .thenComparing(s -> s.speedup() == null ? 0 : -s.speedup())
            .thenComparingLong(SuggestionItem::id);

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
                item.leadProblemId(), toMeasure(item.measure()), item.activity(), toWontFix(item.wontFix()));
    }

    static ProblemMeasure toMeasure(io.github.akulebyakin.qopt.api.problem.service.ProblemMeasure measure) {
        return measure == null ? null : new ProblemMeasure(measure.value(), measure.unit().name());
    }

    /**
     * The problem with the suggestions the suggestion feature mapped.
     *
     * @param topQueryFixes suggestions of the findings of {@link ProblemDetails#topQueries()}
     */
    static ProblemDetail toDetail(ProblemDetails details, List<Suggestion> suggestions,
            List<SuggestionItem> topQueryFixes) {
        ProblemItem item = details.summary();
        return new ProblemDetail(item.id(), item.type(), item.status(), item.title(), item.summary(), item.endpoint(),
                item.placeInCode(), item.calls(), item.shareOfTime(), item.totalDurationMs(), item.lastDetectedAt(),
                item.leadProblemId(), toMeasure(item.measure()), item.activity(), toWontFix(item.wontFix()), details.projectId(),
                details.query(), details.readQuery(), details.callPath(),
                toEvidence(details.nPlusOne()), toEvidence(details.fullScan()),
                details.facts().stream().map(f -> new ProblemFact(f.name(), f.label(), f.value(), f.unit())).toList(),
                suggestions,
                noSuggestionReason(details, suggestions), ProblemTexts.fixTitle(item.type()), details.sameQuery().stream()
                        .map(ProblemMapper::toRelated).toList(),
                details.topQueries().stream().map(q -> toTopQuery(q, topQueryFixes)).toList(),
                toTrace(details.trace()));
    }

    static WontFix toWontFix(ProblemItem.WontFix mark) {
        return mark == null ? null : new WontFix(mark.reason(), mark.markedAt(), mark.markedBy());
    }

    static RelatedProblem toRelated(ProblemDetails.RelatedProblem r) {
        return new RelatedProblem(r.id(), r.type(), r.title(), r.likelyCause());
    }

    /**
     * A repeated query with the finding to open and its best fix. The finding is the one the fix belongs to, so that
     * both links lead to the same subject; without a fix, the likely cause.
     */
    static TopQuery toTopQuery(ProblemDetails.TopQuery query, List<SuggestionItem> fixes) {
        List<ProblemDetails.RelatedProblem> findings = query.findings();
        SuggestionItem fix = fixes.stream()
                .filter(s -> s.status() != RecommendationStatus.REJECTED)
                .filter(s -> findings.stream().anyMatch(f -> s.problemIds().contains(f.id())))
                .min(BEST_FIRST).orElse(null);
        ProblemDetails.RelatedProblem finding = findings.stream()
                .filter(f -> fix == null || fix.problemIds().contains(f.id())).findFirst().orElse(null);
        return new TopQuery(query.perRequest(), query.query(), finding == null ? null : toRelated(finding),
                fix == null ? null : SuggestionMapper.toSummary(fix));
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
