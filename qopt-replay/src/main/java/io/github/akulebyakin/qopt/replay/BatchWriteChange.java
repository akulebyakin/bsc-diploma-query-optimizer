package io.github.akulebyakin.qopt.replay;

import java.util.Objects;

/**
 * A write sent row by row that the fix sends as one JDBC batch (ADR 0066, method W; check C05 of
 * {@code docs/checks/README.md}).
 *
 * @param sql  the captured single-row INSERT with placeholders
 * @param rows rows one request writes (the largest repeat in a request, at least 2)
 */
public record BatchWriteChange(String sql, int rows) {

    public BatchWriteChange {
        Objects.requireNonNull(sql, "sql");
        if (rows < 2) {
            throw new IllegalArgumentException("a batch needs at least 2 rows");
        }
    }
}
