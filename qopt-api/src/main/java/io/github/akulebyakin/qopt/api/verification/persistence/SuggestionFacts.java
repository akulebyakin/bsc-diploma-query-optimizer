package io.github.akulebyakin.qopt.api.verification.persistence;

import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;

/**
 * A recommendation with what the verification screens need about it and its problem.
 *
 * @param change    the proposed change in one line: index DDL, rewritten SQL or the first ORM change
 * @param beforeSql the statement the change targets (decides whether it changes data)
 * @param endpoint  name of the problem's endpoint; null for statements outside an HTTP request
 * @param problemSql   fingerprint text of the problem's query (as {@code v_problem_list.statement_sql})
 * @param scannedTable table of the full-scan evidence of the problem's latest detection; null for other types
 * @param scanFilter   filter of the same evidence
 * @param subject      what a finding of a catalog check is about ({@code v_problem_list.subject})
 * @param problemIds   every problem the suggestion addresses, the primary problem first (ADR 0034)
 * @param mergedIntoId survivor this duplicate was merged into by V20; null for a current suggestion
 */
public record SuggestionFacts(long id, long projectId, long problemId, ProblemType problemType, Long endpointId,
        long fingerprintId, RecommendationKind kind, RecommendationStatus status, String title, String beforeSql,
        String change, String endpoint, String problemSql, String scannedTable, String scanFilter, String subject,
        List<Long> problemIds,
        Long mergedIntoId) {

    public SuggestionFacts {
        problemIds = List.copyOf(problemIds);
    }
}
