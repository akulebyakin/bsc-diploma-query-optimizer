package io.github.akulebyakin.qopt.api.problem.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * A problem with its evidence (SCR-06), without its suggestions, which the suggestion feature adds.
 *
 * @param query       normalized SQL without values (the fingerprint)
 * @param callPath    places in code from the request to the statement; one entry (the recorded application frame) or
 *                    none, because the collector stores one frame per statement
 * @param nPlusOne    evidence of an N+1 problem, null for other types
 * @param fullScan    evidence of a full scan, null for other types
 * @param facts       evidence of a check of the catalog (ADR 0050) in display order; empty for N+1 and full scan
 * @param sameQuery   the other findings of the same query or the same missing index, the likely cause first (ADR 0074, 0085)
 * @param topQueries  the most repeated queries of a CHATTY_REQUEST finding (ADR 0081); empty for other types
 * @param wontFix     why the team will not fix it (ADR 0099); null without the mark
 * @param trace       the trace before and after (ADR 0065); null before the first measured analysis
 */
public record ProblemDetails(ProblemItem summary, long projectId, String query, boolean readQuery,
        List<String> callPath, NPlusOneFacts nPlusOne, FullScanFacts fullScan, List<Fact> facts, Trace trace,
        List<RelatedProblem> sameQuery, List<TopQuery> topQueries, WontFix wontFix) {

    /** The mark "Won't fix"; {@code markedBy} is masked, null after the user was deleted. */
    public record WontFix(String reason, Instant markedAt, String markedBy) {
    }

    /** Name of the fact that says why a check of the catalog stores no suggestion. */
    public static final String NO_SUGGESTION_REASON = "no_suggestion_reason";

    public ProblemDetails {
        callPath = List.copyOf(callPath);
        facts = List.copyOf(facts);
        sameQuery = List.copyOf(sameQuery);
        topQueries = List.copyOf(topQueries);
    }

    /** Without a trace comparison and other findings. */
    public ProblemDetails(ProblemItem summary, long projectId, String query, boolean readQuery,
            List<String> callPath, NPlusOneFacts nPlusOne, FullScanFacts fullScan, List<Fact> facts) {
        this(summary, projectId, query, readQuery, callPath, nPlusOne, fullScan, facts, null, List.of(), List.of(), null);
    }

    /** Without facts (N+1 and full scan). */
    public ProblemDetails(ProblemItem summary, long projectId, String query, boolean readQuery,
            List<String> callPath, NPlusOneFacts nPlusOne, FullScanFacts fullScan) {
        this(summary, projectId, query, readQuery, callPath, nPlusOne, fullScan, List.of());
    }

    /**
     * The query that causes the problem, for the report of an agent; null for a problem of the schema or of a
     * setting, which is attached to a query only because every problem needs one.
     */
    public String ownQuery() {
        return ProblemTexts.hasOwnStatement(summary.type()) ? query : null;
    }

    /** The value of the fact {@code name}, or null. */
    public String fact(String name) {
        return facts.stream().filter(f -> f.name().equals(name)).map(Fact::value).findFirst().orElse(null);
    }

    /** Another finding with the same cause; {@code likelyCause} marks the one that leads. */
    public record RelatedProblem(long id, ProblemType type, String title, boolean likelyCause) {
    }

    /**
     * One of the most repeated queries of a chatty request.
     *
     * @param perRequest average executions per request
     * @param query      normalized SQL; cut to 120 characters when the cut text fits several queries
     * @param findings   other findings of this query in the same analysis, the likely cause first; empty when it has
     *                   none or the cut text fits several queries
     */
    public record TopQuery(double perRequest, String query, List<RelatedProblem> findings) {

        public TopQuery {
            findings = List.copyOf(findings);
        }
    }

    /** One named fact of a check of the catalog; {@code unit} null without one. */
    public record Fact(String name, String label, String value, String unit) {
    }

    /** Evidence of an N+1 problem: repetitions, the sample request and the threshold of the detecting run. */
    public record NPlusOneFacts(int repeated, int queriesInRequest, int threshold, Integer affectedRequests,
            List<Boolean> sequence) {

        public NPlusOneFacts {
            sequence = List.copyOf(sequence);
        }
    }

    /**
     * Evidence of a full scan: the table and the planner estimates.
     *
     * @param noSuggestionReason why the analysis proposed no index (V21); null when it proposed one
     */
    public record FullScanFacts(String table, double tableRows, double planRows, String filter,
            String noSuggestionReason) {
    }

    /**
     * The problem's endpoint in one analysis (ADR 0065).
     *
     * @param executions executions of the problem's statement; a JDBC batch counts once
     */
    public record Measure(long analysisRunId, Instant measuredAt, long requests, long executions,
            long endpointStatements, int maxBatchSize) {

        public double executionsPerRequest() {
            return (double) executions / requests;
        }

        public double statementsPerRequest() {
            return (double) endpointStatements / requests;
        }
    }

    /**
     * Before (first analysis that found the problem) and after (newest later analysis that saw its endpoint).
     *
     * @param after  null until a later analysis saw the endpoint
     * @param change FEWER, SAME or MORE executions per request; null without {@code after}
     */
    public record Trace(Measure before, Measure after, String change) {

        /** Change of executions per request that counts as one: 10 %, above the noise of a page size or a cache. */
        static final double TOLERANCE = 0.10;

        /** From none, one or two measures in run order; null for none. */
        public static Trace of(List<Measure> measures) {
            if (measures.isEmpty()) {
                return null;
            }
            Measure before = measures.getFirst();
            Measure after = measures.size() > 1 ? measures.get(1) : null;
            return new Trace(before, after, after == null ? null : change(before, after));
        }

        static String change(Measure before, Measure after) {
            double b = before.executionsPerRequest();
            double a = after.executionsPerRequest();
            if (b == 0) {
                return a == 0 ? "SAME" : "MORE";
            }
            double ratio = a / b;
            if (ratio < 1 - TOLERANCE) {
                return "FEWER";
            }
            return ratio > 1 + TOLERANCE ? "MORE" : "SAME";
        }
    }
}
