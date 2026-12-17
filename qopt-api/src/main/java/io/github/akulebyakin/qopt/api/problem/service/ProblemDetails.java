package io.github.akulebyakin.qopt.api.problem.service;

import java.util.List;

/**
 * A problem with its evidence (SCR-06), without its suggestions, which the suggestion feature adds.
 *
 * @param query       normalized SQL without values (the fingerprint)
 * @param callPath    places in code from the request to the statement; one entry (the recorded application frame) or
 *                    none, because the collector stores one frame per statement
 * @param nPlusOne    evidence of an N+1 problem, null for other types
 * @param fullScan    evidence of a full scan, null for other types
 * @param facts       evidence of a check of the catalog (ADR 0050) in display order; empty for N+1 and full scan
 */
public record ProblemDetails(ProblemItem summary, long projectId, String query, boolean readQuery,
        List<String> callPath, NPlusOneFacts nPlusOne, FullScanFacts fullScan, List<Fact> facts) {

    /** Name of the fact that says why a check of the catalog stores no suggestion. */
    public static final String NO_SUGGESTION_REASON = "no_suggestion_reason";

    public ProblemDetails {
        callPath = List.copyOf(callPath);
        facts = List.copyOf(facts);
    }

    /** Without facts (N+1 and full scan). */
    public ProblemDetails(ProblemItem summary, long projectId, String query, boolean readQuery,
            List<String> callPath, NPlusOneFacts nPlusOne, FullScanFacts fullScan) {
        this(summary, projectId, query, readQuery, callPath, nPlusOne, fullScan, List.of());
    }

    /** The value of the fact {@code name}, or null. */
    public String fact(String name) {
        return facts.stream().filter(f -> f.name().equals(name)).map(Fact::value).findFirst().orElse(null);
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
}
