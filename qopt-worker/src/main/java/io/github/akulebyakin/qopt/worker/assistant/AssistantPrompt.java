package io.github.akulebyakin.qopt.worker.assistant;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.Problem;

/**
 * The prompt for one full-scan problem (ADR 0027). Only what the platform stores anyway: the statement with
 * placeholders (bind values are never collected, US1.4), the scanned table with its planner estimate and the scan
 * filter, the endpoint and the code location. No data rows, no values. The text is deterministic, so its SHA-256
 * identifies the question; answers are cached and recorded by it.
 */
public final class AssistantPrompt {

    /** Version of the prompt text; part of the text, so a new version gives new hashes. */
    static final int VERSION = 1;

    private AssistantPrompt() {
    }

    public static String of(Problem p) {
        Problem.FullScan scan = p.fullScan();
        StringBuilder text = new StringBuilder();
        text.append("qopt assistant prompt v").append(VERSION).append('\n');
        text.append("""
                Task: a PostgreSQL statement of a Spring/Hibernate application reads a whole table. Explain why, and \
                propose at most 3 changes. Allowed: one CREATE INDEX on the scanned table, or a rewrite of the \
                statement as one SELECT that returns the same rows for every parameter value. Answer with JSON only: \
                {"explanation": "...", "candidates": [{"kind": "CREATE_INDEX" or "QUERY_REWRITE", "sql": "..."}]}. \
                Parameters are written as ?; never invent values.
                """);
        text.append("Statement: ").append(p.statementSql()).append('\n');
        text.append("Scanned table: ").append(scan.schema()).append('.').append(scan.table())
                .append(", about ").append(Math.round(scan.tableRows())).append(" rows").append('\n');
        text.append("Filter of the sequential scan: ").append(scan.filter() == null ? "none" : scan.filter())
                .append('\n');
        if (scan.noSuggestionReason() != null) {
            text.append("Why the rule-based advisor proposed no index: ").append(scan.noSuggestionReason())
                    .append('\n');
        }
        text.append("Endpoint: ").append(p.endpoint() == null ? "outside an HTTP request" : p.endpoint()).append('\n');
        if (p.location() != null && p.location().known()) {
            text.append("Code location: ").append(p.location().className()).append('.')
                    .append(p.location().methodName()).append("()\n");
        }
        return text.toString();
    }

    public static String sha256(String prompt) {
        return StatementFingerprint.sha256(prompt);
    }
}
