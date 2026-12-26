package io.github.akulebyakin.qopt.api.problem.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.data.domain.Page;

/**
 * Queries of the problem pages that a derived or annotated repository method cannot express: the filtered page of
 * {@code v_problem_list} with the evidence of the latest detection, the same row for one problem, and the sample
 * request of an N+1 problem. Each method sends a fixed number of statements, whatever the number of rows.
 */
public interface ProblemSearch {

    /** Most statements of the sample request returned (the strip of SCR-06). */
    int MAX_SAMPLE = 200;

    /** One page of problems: the page query and the count query. */
    Page<ProblemRow> search(ProblemCriteria criteria);

    /** One problem with the evidence of its latest detection; empty when unknown or never detected. */
    Optional<ProblemRow> findRow(long problemId);

    /** Every open problem of a project that belongs to an endpoint, the largest share of time first (one statement). */
    List<ProblemRow> findOpenAtEndpoints(long projectId);

    /** Every finding of the query that {@code leadProblemId} leads, the lead included, by id (ADR 0074). */
    List<ProblemRow> findSameQuery(long leadProblemId);

    /** The given problems with their evidence, by id; one statement (none for an empty list). */
    List<ProblemRow> findRows(Collection<Long> problemIds);

    /**
     * Statements behind the shortened texts of a CHATTY_REQUEST finding (ADR 0081): every query of the problem's
     * endpoint whose text shortens to one of them, with its other findings of the same analysis.
     */
    List<TopStatementRow> topStatements(long problemId, long analysisRunId, Collection<String> texts);

    /**
     * The facts with one of {@code names} of the latest detection of each problem; one statement (none for an empty
     * list).
     */
    Map<Long, Map<String, String>> latestFacts(Collection<Long> problemIds, Collection<String> names);

    /** Facts of one detection by a check of the catalog (ADR 0050) in display order; empty for N+1 and full scan. */
    List<ProblemFactRow> facts(long problemId, long analysisRunId);

    /**
     * Executions of each problem's statement at its endpoint per part of a window (ADR 0062). One statement, whatever
     * the number of problems (none for an empty list); parts without an execution have no row.
     *
     * @param from          start of the window (inclusive)
     * @param bucketSeconds length of one part
     * @param buckets       number of parts; statements after the last part are left out
     */
    List<ActivityRow> activity(Collection<Long> problemIds, Instant from, long bucketSeconds, int buckets);

    /**
     * Trace of the problem's endpoint in the first analysis that found the problem and in the newest later one, in
     * this order (ADR 0065): none, one or two rows.
     */
    List<TraceMeasureRow> traceMeasures(long problemId);

    /** Threshold of the detecting run and the statements of the request that ran the problem's statement most often. */
    RequestSample requestSample(long problemId, long analysisRunId);
}
