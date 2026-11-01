package io.github.akulebyakin.qopt.platform.testsupport;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * NFR4 check: searches every {@code text}, {@code varchar}, {@code char} and {@code jsonb} column of the metadata
 * database (all non-system schemas) for marker strings, e.g. raw bind values used by a test application.
 * Matching is a plain substring search ({@code strpos}), so markers need no escaping. Reusable by any test that
 * has a {@link JdbcTemplate} on the metadata database.
 */
public final class MetadataDbScanner {

    public record Column(String schema, String table, String column, String dataType) {
    }

    public record Hit(Column column, String marker, long rows) {
    }

    private final JdbcTemplate jdbc;

    public MetadataDbScanner(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Text-like columns of ordinary tables outside the PostgreSQL system schemas. */
    public List<Column> scannedColumns() {
        return jdbc.query("""
                SELECT c.table_schema, c.table_name, c.column_name, c.data_type
                FROM information_schema.columns c
                JOIN information_schema.tables t
                  ON t.table_schema = c.table_schema AND t.table_name = c.table_name
                WHERE t.table_type = 'BASE TABLE'
                  AND c.table_schema NOT IN ('pg_catalog', 'information_schema')
                  AND c.table_schema NOT LIKE 'pg_toast%'
                  AND c.data_type IN ('text', 'character varying', 'character', 'jsonb')
                ORDER BY c.table_schema, c.table_name, c.ordinal_position""",
                (rs, n) -> new Column(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    /** Every (column, marker) pair with at least one matching row. */
    public List<Hit> scan(Collection<String> markers) {
        List<Hit> hits = new ArrayList<>();
        for (Column column : scannedColumns()) {
            String sql = "SELECT count(*) FROM " + quote(column.schema()) + "." + quote(column.table())
                    + " WHERE strpos(" + quote(column.column()) + "::text, ?) > 0";
            for (String marker : markers) {
                Long rows = jdbc.queryForObject(sql, Long.class, marker);
                if (rows != null && rows > 0) {
                    hits.add(new Hit(column, marker, rows));
                }
            }
        }
        return hits;
    }

    private static String quote(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }
}
