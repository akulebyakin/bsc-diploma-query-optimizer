package io.github.akulebyakin.qopt.api.problem.service;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.problem.persistence.FullScanEvidenceEntity;
import io.github.akulebyakin.qopt.api.problem.persistence.NPlusOneEvidenceEntity;
import io.github.akulebyakin.qopt.api.problem.persistence.ProblemCriteria;
import io.github.akulebyakin.qopt.api.problem.persistence.ProblemFactRow;
import io.github.akulebyakin.qopt.api.problem.persistence.ProblemListView;
import io.github.akulebyakin.qopt.api.problem.persistence.ProblemRepository;
import io.github.akulebyakin.qopt.api.problem.persistence.ProblemRow;
import io.github.akulebyakin.qopt.api.problem.persistence.ProblemSort;
import io.github.akulebyakin.qopt.api.problem.persistence.ProjectFacts;
import io.github.akulebyakin.qopt.api.problem.persistence.RequestSample;
import io.github.akulebyakin.qopt.api.problem.persistence.TopStatementRow;
import io.github.akulebyakin.qopt.api.problem.persistence.WontFixRow;
import io.github.akulebyakin.qopt.api.problem.persistence.WontFixRows;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Problems of a project (operations {@code listProblems} and {@code getProblem}), ported from the platform's
 * {@code ProblemBrowser}. Read-only transactions with a fixed number of statements: the list sends the project facts,
 * the page, the count and, when the page has them, the numbers of the check catalog and the marks "Won't fix"; the detail sends the
 * row, the trace measures (ADR 0065), the mark "Won't fix" of a problem that has it (ADR 0099) and, for N+1, the sample request;
 * for a chatty request, the findings of its most repeated queries (ADR 0081).
 */
@Service
public class ProblemService {

    /** {@code analysis_run.full_scan_status} when the analysis had no database copy (I-03). */
    static final String FULL_SCAN_SKIPPED = "SKIPPED";

    private static final double NANOS_PER_MILLI = 1_000_000d;

    private final ProblemRepository problems;
    private final WontFixRows wontFix;
    private final Clock clock;

    public ProblemService(ProblemRepository problems, WontFixRows wontFix, Clock clock) {
        this.problems = problems;
        this.wontFix = wontFix;
        this.clock = clock;
    }

    /**
     * One page of the problems of a project.
     *
     * @throws ApiException {@code NOT_FOUND} when the project does not exist
     */
    @Transactional(readOnly = true)
    public ProblemPage listProblems(long projectId, ProblemFilter filter) {
        ProjectFacts facts = problems.projectFacts(projectId);
        if (!facts.getProjectExists()) {
            throw new ApiException(ErrorCode.NOT_FOUND, "project " + projectId + " does not exist");
        }
        ProblemCriteria criteria = new ProblemCriteria(projectId, filter.endpoint(), filter.type(), filter.status(),
                filter.period() == null ? null : clock.instant().minus(filter.period()), filter.search(),
                filter.byCalls() ? ProblemSort.CALLS : ProblemSort.SHARE, filter.ascending(), filter.page(),
                filter.size());
        Page<ProblemRow> page = problems.search(criteria);
        ActivityWindow window = ActivityWindow.of(filter.period(), clock.instant());
        List<Long> ids = page.getContent().stream().map(row -> row.problem().getProblemId()).toList();
        Map<Long, List<Integer>> activity = window.series(problems.activity(ids, window.from(),
                window.bucketSeconds(), window.buckets()));
        Map<Long, Map<String, String>> numbers = problems.latestFacts(page.getContent().stream()
                .filter(row -> ProblemMeasure.fromFacts(row.problem().getType()))
                .map(row -> row.problem().getProblemId()).toList(), ProblemMeasure.factNames());
        Map<Long, WontFixRow> marks = marks(page.getContent());
        List<ProblemItem> items = page.getContent().stream()
                .map(row -> summary(row, numbers.getOrDefault(row.problem().getProblemId(), Map.of()),
                        window.seriesOf(activity, row.problem().getProblemId()),
                        marks.get(row.problem().getProblemId())))
                .toList();
        return new ProblemPage(items, facts.getHasQueries(), FULL_SCAN_SKIPPED.equals(facts.getFullScanStatus()),
                filter.page(), filter.size(), page.getTotalElements(), page.getTotalPages());
    }

    /**
     * One problem with its evidence.
     *
     * @throws ApiException {@code NOT_FOUND} when the problem does not exist
     */
    @Transactional(readOnly = true)
    public ProblemDetails getProblem(long problemId) {
        ProblemRow row = row(problemId);
        ProblemListView view = row.problem();
        // the detail has no period: its activity is the last 24 hours (ADR 0062)
        ActivityWindow window = ActivityWindow.of(null, clock.instant());
        Map<Long, List<Integer>> activity = window.series(problems.activity(List.of(problemId), window.from(),
                window.bucketSeconds(), window.buckets()));
        ProblemDetails.NPlusOneFacts nPlusOne = null;
        ProblemDetails.FullScanFacts fullScan = null;
        List<ProblemDetails.Fact> facts = List.of();
        List<ProblemDetails.TopQuery> topQueries = List.of();
        if (view.getType() == ProblemType.N_PLUS_ONE) {
            nPlusOne = nPlusOne(row.nPlusOne(), problems.requestSample(problemId, view.getLastRunId()));
        } else if (row.fullScan() != null) {
            FullScanEvidenceEntity evidence = row.fullScan();
            fullScan = new ProblemDetails.FullScanFacts(evidence.getTableName(), evidence.getTableRows(),
                    evidence.getPlanRows(), evidence.getScanFilter(), evidence.getNoSuggestionReason());
        } else if (view.getType() != ProblemType.FULL_SCAN && view.getLastRunId() != null) {
            List<ProblemFactRow> rows = problems.facts(problemId, view.getLastRunId());
            if (view.getType() == ProblemType.CHATTY_REQUEST) {
                topQueries = topQueries(view, rows);
            }
            facts = rows.stream()
                    .map(f -> new ProblemDetails.Fact(f.name(), f.label(), f.value(), f.unit())).toList();
        }
        ProblemItem summary = summary(row, facts.stream()
                        .collect(Collectors.toMap(ProblemDetails.Fact::name, ProblemDetails.Fact::value, (a, b) -> a)),
                window.seriesOf(activity, problemId), marks(List.of(row)).get(problemId));
        List<String> callPath = summary.placeInCode() == null ? List.of() : List.of(summary.placeInCode());
        ProblemDetails.Trace trace = ProblemDetails.Trace.of(problems.traceMeasures(problemId).stream()
                .map(m -> new ProblemDetails.Measure(m.analysisRunId(), m.measuredAt(), m.requests(), m.executions(),
                        m.endpointStatements(), m.maxBatchSize()))
                .toList());
        return new ProblemDetails(summary, view.getProjectId(), view.getStatementSql(),
                ProblemTexts.isReadQuery(view.getStatementSql()), callPath, nPlusOne, fullScan, facts, trace,
                sameQuery(view), topQueries);
    }

    /** The marks "Won't fix" (ADR 0099) of the rows that have the status; no statement when none has. */
    private Map<Long, WontFixRow> marks(List<ProblemRow> rows) {
        return wontFix.find(rows.stream().map(ProblemRow::problem)
                .filter(p -> p.getStatus() == ProblemStatus.WONT_FIX).map(ProblemListView::getProblemId).toList());
    }

    /**
     * Checks that a problem exists as {@link #getProblem} shows it.
     *
     * @throws ApiException {@code NOT_FOUND} when it does not
     */
    void requireProblem(long problemId) {
        row(problemId);
    }

    /**
     * The recorded place in the code.
     *
     * @throws ApiException {@code NOT_FOUND} when the problem does not exist
     */
    @Transactional(readOnly = true)
    public CodeLocation codeLocation(long problemId) {
        ProblemListView view = row(problemId).problem();
        if (!ProblemTexts.hasOwnStatement(view.getType())) {
            // a problem of the schema or of a setting has no place in the code (ADR 0105)
            return new CodeLocation(view.getProjectId(), null, null, null);
        }
        Integer line = view.getLineNumber();
        return new CodeLocation(view.getProjectId(), view.getClassName(), view.getMethodName(),
                line == null || line < 1 ? null : line);
    }

    private ProblemRow row(long problemId) {
        return problems.findRow(problemId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "problem " + problemId + " does not exist"));
    }

    /** The most repeated queries of a chatty request with their own findings (ADR 0081): at most two statements. */
    private List<ProblemDetails.TopQuery> topQueries(ProblemListView view, List<ProblemFactRow> facts) {
        List<TopQueries.Top> tops = TopQueries.parse(facts);
        List<TopStatementRow> statements = problems.topStatements(view.getProblemId(), view.getLastRunId(),
                tops.stream().map(TopQueries.Top::text).distinct().toList());
        Map<Long, ProblemRow> findings = problems.findRows(statements.stream().map(TopStatementRow::problemId)
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(r -> r.problem().getProblemId(), r -> r));
        return tops.stream().map(top -> {
            List<TopStatementRow> matches = TopQueries.matches(top.text(), statements);
            return new ProblemDetails.TopQuery(top.perRequest(),
                    matches.isEmpty() ? top.text() : matches.getFirst().sql(),
                    matches.stream().map(TopStatementRow::problemId).distinct().map(findings::get)
                            .filter(Objects::nonNull)
                            .map(r -> new ProblemDetails.RelatedProblem(r.problem().getProblemId(),
                                    r.problem().getType(), title(r),
                                    r.problem().getProblemId().equals(r.problem().getLeadProblemId())))
                            .sorted(Comparator.comparing(r -> !r.likelyCause()))
                            .toList());
        }).toList();
    }

    /** The open problems of a project that belong to an endpoint, the largest share of time first (Live page). */
    @Transactional(readOnly = true)
    public List<EndpointProblem> openProblemsAtEndpoints(long projectId) {
        return problems.findOpenAtEndpoints(projectId).stream()
                .map(row -> new EndpointProblem(row.problem().getEndpoint(), row.problem().getProblemId(),
                        row.problem().getType(), title(row)))
                .toList();
    }

    /** The other findings with the problem's cause: the same query or the same missing index; the likely cause first. */
    private List<ProblemDetails.RelatedProblem> sameQuery(ProblemListView view) {
        long lead = view.getLeadProblemId();
        return problems.findSameQuery(lead).stream()
                .filter(r -> !r.problem().getProblemId().equals(view.getProblemId()))
                .map(r -> new ProblemDetails.RelatedProblem(r.problem().getProblemId(), r.problem().getType(),
                        title(r), r.problem().getProblemId() == lead))
                .sorted(Comparator.comparing(r -> !r.likelyCause()))
                .toList();
    }

    private static String title(ProblemRow row) {
        ProblemListView view = row.problem();
        FullScanEvidenceEntity fullScan = row.fullScan();
        return ProblemTexts.title(view.getType(), view.getStatementSql(), new ProblemTexts.Evidence(
                fullScan == null ? null : fullScan.getTableName(), fullScan == null ? null : fullScan.getScanFilter(),
                view.getSubject(), view.getEndpoint()));
    }

    private static ProblemDetails.NPlusOneFacts nPlusOne(NPlusOneEvidenceEntity evidence, RequestSample sample) {
        int repeated = evidence == null ? (int) sample.repeated().stream().filter(Boolean::booleanValue).count()
                : evidence.getRepeatMax();
        return new ProblemDetails.NPlusOneFacts(repeated, sample.statements(),
                sample.threshold() == null ? 0 : sample.threshold(),
                evidence == null ? null : evidence.getAffectedRequests(), sample.repeated());
    }

    /** How large the problem is: from its evidence, or from the facts of a check of the catalog. */
    private static ProblemMeasure measure(ProblemRow row, Map<String, String> facts) {
        if (row.nPlusOne() != null) {
            return new ProblemMeasure(row.nPlusOne().getRepeatMax(), ProblemMeasure.Unit.TIMES);
        }
        if (row.fullScan() != null) {
            return new ProblemMeasure(row.fullScan().getTableRows(), ProblemMeasure.Unit.ROWS);
        }
        return ProblemMeasure.ofFacts(row.problem().getType(), facts);
    }

    static ProblemItem summary(ProblemRow row, Map<String, String> facts, List<Integer> activity, WontFixRow mark) {
        ProblemListView view = row.problem();
        NPlusOneEvidenceEntity nPlusOne = row.nPlusOne();
        FullScanEvidenceEntity fullScan = row.fullScan();
        return new ProblemItem(view.getProblemId(), view.getType(), view.getStatus(),
                title(row),
                ProblemTexts.summary(view.getType(), nPlusOne == null ? null : nPlusOne.getRepeatMax(),
                        fullScan == null ? null : fullScan.getTableRows(), view.getEndpoint()),
                view.getEndpoint(), ProblemTexts.placeInCode(view.getType(), view.getClassName(),
                        view.getMethodName()),
                view.getCalls() == null ? 0 : view.getCalls(),
                view.getShareOfEndpointTime(),
                view.getTotalDurationNs() == null ? 0 : view.getTotalDurationNs() / NANOS_PER_MILLI,
                view.getLastDetectedAt(), view.getLeadProblemId(), measure(row, facts), activity,
                mark == null ? null : new ProblemItem.WontFix(mark.reason(), mark.markedAt(), mark.markedBy()));
    }
}
