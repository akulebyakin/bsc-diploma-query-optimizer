package io.github.akulebyakin.qopt.replay.params;

import java.util.Objects;

/**
 * A table column resolved from a statement.
 *
 * @param schema schema name as written in the statement, or {@code null} if unqualified
 * @param table  table name (case-folded like PostgreSQL does)
 * @param column column name (case-folded like PostgreSQL does)
 */
public record ColumnRef(String schema, String table, String column) {

    public ColumnRef {
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(column, "column");
    }

    /** Table reference with every part double-quoted, safe to put into generated SQL. */
    public String quotedTable() {
        return schema == null ? quote(table) : quote(schema) + "." + quote(table);
    }

    public String quotedColumn() {
        return quote(column);
    }

    @Override
    public String toString() {
        return (schema == null ? "" : schema + ".") + table + "." + column;
    }

    static String quote(String name) {
        return '"' + name.replace("\"", "\"\"") + '"';
    }
}
