package io.github.akulebyakin.qopt.replay.params;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A single-row {@code INSERT INTO table (c1, ..., cn) VALUES (?, ..., ?)} as an ORM sends it (ADR 0066, method W):
 * the target table and the column of each placeholder. Any other shape (literals, expressions, several rows,
 * {@code SELECT}, {@code ON CONFLICT}, {@code RETURNING}) is not recognised, and the write replay is refused.
 *
 * @param schema  schema of the table, null when the statement does not name one
 * @param table   table name as PostgreSQL resolves it
 * @param columns one column per placeholder, in order
 */
public record InsertShape(String schema, String table, List<String> columns) {

    public InsertShape {
        columns = List.copyOf(columns);
    }

    /** The shape of {@code sql}, or empty when it is not a single-row INSERT with one placeholder per column. */
    public static Optional<InsertShape> of(String sql) {
        List<SqlToken> t = SqlLexer.tokenize(sql);
        int i = 0;
        if (t.size() < 8 || !t.get(i++).isKeyword("insert") || !t.get(i++).isKeyword("into") || !t.get(i).isName()) {
            return Optional.empty();
        }
        String schema = null;
        String table = t.get(i++).name();
        if (i + 1 < t.size() && t.get(i).is(".") && t.get(i + 1).isName()) {
            schema = table;
            table = t.get(i + 1).name();
            i += 2;
        }
        List<String> columns = new ArrayList<>();
        if (i >= t.size() || !t.get(i++).is("(")) {
            return Optional.empty();
        }
        while (i < t.size() && t.get(i).isName()) {
            columns.add(t.get(i++).name());
            if (i < t.size() && t.get(i).is(",")) {
                i++;
            } else {
                break;
            }
        }
        if (columns.isEmpty() || i >= t.size() || !t.get(i++).is(")") || i >= t.size()
                || !t.get(i++).isKeyword("values") || i >= t.size() || !t.get(i++).is("(")) {
            return Optional.empty();
        }
        for (int c = 0; c < columns.size(); c++) {
            if (i >= t.size() || t.get(i++).kind() != SqlToken.Kind.PLACEHOLDER) {
                return Optional.empty();
            }
            boolean last = c == columns.size() - 1;
            if (i >= t.size() || !t.get(i++).is(last ? ")" : ",")) {
                return Optional.empty();
            }
        }
        if (i < t.size() && t.get(i).is(";")) {
            i++;
        }
        return i == t.size() ? Optional.of(new InsertShape(schema, table, columns)) : Optional.empty();
    }

    /** {@code SELECT c1, ..., cn FROM table LIMIT ?}: existing rows whose values are written again. */
    public String sampleSql() {
        StringBuilder sb = new StringBuilder("select ");
        for (int c = 0; c < columns.size(); c++) {
            sb.append(c == 0 ? "" : ", ").append(quote(columns.get(c)));
        }
        return sb.append(" from ").append(quotedTable()).append(" limit ?").toString();
    }

    /** The target table, quoted and with its schema when the statement names one. */
    public String quotedTable() {
        return (schema == null ? "" : quote(schema) + '.') + quote(table);
    }

    /** The largest value of {@code column}; a new key continues after it. */
    public String largestValueSql(String column) {
        return "select max(" + quote(column) + ") from " + quotedTable();
    }

    static String quote(String name) {
        return '"' + name.replace("\"", "\"\"") + '"';
    }
}
