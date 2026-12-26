package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.StatementEvent;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Compares the rows that a job or an activity reads with those of its previous run in this application (ADR 0087).
 * Used by the sender thread only, so it costs the application no time and needs no lock.
 */
final class RepeatedRows {

    /** Statements of background work that are remembered; the ones not seen for the longest time go first. */
    private static final int MAX_STATEMENTS = 200;

    private final Map<Key, Runs> statements = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Runs> eldest) {
            return size() > MAX_STATEMENTS;
        }
    };

    private record Key(String endpoint, String sql) {
    }

    private static final class Runs {
        private String runId;
        private RowSketch current = new RowSketch();
        private RowSketch previous;
    }

    /** Whether work of this kind is compared: work that starts again by itself to look for something to do. */
    static boolean compares(String kind) {
        return WorkKind.JOB.name().equals(kind) || WorkKind.ACTIVITY.name().equals(kind);
    }

    /**
     * How many of the {@code rows} that the statement read were read by the previous run too.
     *
     * @return null if there is no previous run or the rows cannot be compared
     */
    Long compare(StatementEvent statement, long rows, RowSketch read) {
        if (read == null || !read.comparable() || statement.requestId() == null) {
            return null;
        }
        Runs runs = statements.computeIfAbsent(new Key(statement.endpoint(), statement.sql()), key -> new Runs());
        if (!statement.requestId().equals(runs.runId)) {
            runs.previous = runs.runId == null ? null : runs.current;
            runs.current = new RowSketch();
            runs.runId = statement.requestId();
        }
        runs.current.addAll(read);
        Double share = runs.previous == null ? null : read.shareIn(runs.previous);
        return share == null ? null : Math.round(share * rows);
    }
}
