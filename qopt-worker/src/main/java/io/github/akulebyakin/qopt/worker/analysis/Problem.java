package io.github.akulebyakin.qopt.worker.analysis;

import java.util.List;
import java.util.Objects;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

/**
 * A detected problem as stored and listed (US5.1 data). {@code id} is null before it is stored and stays the same
 * across runs ({@link #key()}). Exactly one of
 * {@code nPlusOne}, {@code fullScan} and {@code generic} is set: the first two for their types, {@code generic} for the
 * checks of the catalog (ADR 0050).
 *
 * @param shareOfEndpointTime time of the problem's statements divided by the time of all statements of the endpoint;
 *                            null when the problem belongs to no endpoint (a mapping, a setting, an index)
 */
public record Problem(
        Long id,
        String type,
        String status,
        String endpoint,
        String fingerprint,
        String statementSql,
        long calls,
        long totalDurationNanos,
        Double shareOfEndpointTime,
        StatementRow.Location location,
        NPlusOne nPlusOne,
        FullScan fullScan,
        Generic generic) {

    public static final String N_PLUS_ONE = ProblemType.N_PLUS_ONE.name();
    public static final String FULL_SCAN = ProblemType.FULL_SCAN.name();
    public static final String OPEN = ProblemStatus.OPEN.name();
    /** Not found by the latest run; the problem returns to {@code OPEN} when it is detected again. */
    public static final String NOT_DETECTED = ProblemStatus.NOT_DETECTED.name();

    /** N+1 or full scan (the types that existed before ADR 0050). */
    public Problem(Long id, String type, String status, String endpoint, String fingerprint, String statementSql,
                   long calls, long totalDurationNanos, Double shareOfEndpointTime, StatementRow.Location location,
                   NPlusOne nPlusOne, FullScan fullScan) {
        this(id, type, status, endpoint, fingerprint, statementSql, calls, totalDurationNanos, shareOfEndpointTime,
                location, nPlusOne, fullScan, null);
    }

    /**
     * Identity across runs: SHA-256 of type, fingerprint, endpoint and, for a full scan, the table. A catalog check
     * with a {@link Generic#subject() subject} is identified by type, subject and endpoint instead, so that the
     * statement it is attached to may change between runs.
     */
    String key() {
        if (generic != null && generic.subject() != null) {
            return StatementFingerprint.sha256(type + "\n\u0001" + generic.subject() + "\n"
                    + (endpoint == null ? "\u0000" : endpoint));
        }
        String table = fullScan == null ? "" : fullScan.schema() + "." + fullScan.table();
        return StatementFingerprint.sha256(type + "\n" + fingerprint + "\n"
                + (endpoint == null ? "\u0000" : endpoint) + "\n" + table);
    }

    /** US2.1 details. */
    public record NPlusOne(String parentSql, int repeatMax, double repeatMedian, int affectedRequests) {
    }

    /**
     * US2.2 details: the scanned table, its estimated rows ({@code reltuples}), the plan's estimated output rows and
     * the scan filter.
     *
     * @param noSuggestionReason why no index was proposed for this scan (V21); null when one was proposed
     */
    public record FullScan(String schema, String table, double tableRows, double planRows, String filter,
                           String noSuggestionReason) {

        /** With an index suggestion, or read before V21. */
        public FullScan(String schema, String table, double tableRows, double planRows, String filter) {
            this(schema, table, tableRows, planRows, filter, null);
        }
    }

    /**
     * Evidence of a catalog check (ADR 0050): named facts in display order.
     *
     * @param subject what the problem is about when that is not the statement (e.g. an index), part of the key; null
     *                to identify the problem by its statement like the other types
     */
    public record Generic(String subject, List<Fact> facts) {

        public Generic {
            facts = List.copyOf(facts);
        }
    }

    /**
     * One fact of a catalog check, stored in {@code problem_fact}.
     *
     * @param name  stable key, e.g. {@code repeats_max}
     * @param label English label shown in the interface
     * @param value formatted value
     * @param unit  unit or null
     */
    public record Fact(String name, String label, String value, String unit) {

        public Fact {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(value, "value");
        }

        public static Fact of(String name, String label, Object value) {
            return new Fact(name, label, String.valueOf(value), null);
        }

        public static Fact of(String name, String label, Object value, String unit) {
            return new Fact(name, label, String.valueOf(value), unit);
        }
    }
}
