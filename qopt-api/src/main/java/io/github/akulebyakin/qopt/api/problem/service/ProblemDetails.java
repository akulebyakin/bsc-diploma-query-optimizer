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
 */
public record ProblemDetails(ProblemItem summary, long projectId, String query, boolean readQuery,
        List<String> callPath, NPlusOneFacts nPlusOne, FullScanFacts fullScan) {

    public ProblemDetails {
        callPath = List.copyOf(callPath);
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
