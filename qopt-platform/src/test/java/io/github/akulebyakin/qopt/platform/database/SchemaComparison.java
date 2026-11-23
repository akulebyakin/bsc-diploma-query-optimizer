package io.github.akulebyakin.qopt.platform.database;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Normalizes two schema dumps and two privilege listings so that they can be compared, and describes their
 * differences readably. Column order inside a table is not compared (migrations add columns at the end); everything
 * else is: types, defaults, NOT NULL, constraint and index names and definitions, triggers, functions, views,
 * comments and rights. Flyway's own history table is ignored.
 */
final class SchemaComparison {

    private static final Pattern CREATE_TABLE = Pattern.compile("(?s)(CREATE TABLE \\S+ \\()\\n(.*)\\n(\\))");

    private SchemaComparison() {
    }

    /** Statements of a {@code pg_dump} output, keyed by their first line, with table columns sorted. */
    static Map<String, String> statements(String dump) {
        StringBuilder text = new StringBuilder();
        for (String line : dump.split("\n")) {
            if (line.startsWith("--") || line.startsWith("SET ") || line.startsWith("SELECT pg_catalog.set_config")
                    || line.startsWith("\\restrict") || line.startsWith("\\unrestrict")) {
                continue;
            }
            text.append(line.stripTrailing()).append('\n');
        }
        Map<String, String> statements = new TreeMap<>();
        for (String raw : text.toString().split(";\\s*\\n")) {
            String statement = raw.strip();
            if (statement.isEmpty() || statement.contains("flyway_schema_history")) {
                continue;
            }
            Matcher table = CREATE_TABLE.matcher(statement);
            if (table.matches()) {
                List<String> columns = new ArrayList<>();
                for (String column : table.group(2).split("\n")) {
                    columns.add(column.strip().replaceAll(",$", ""));
                }
                columns.sort(null);
                statement = table.group(1) + "\n    " + String.join(",\n    ", columns) + "\n)";
            }
            String key = statement.lines().findFirst().orElse("") + (statement.startsWith("ALTER TABLE")
                    ? " " + statement.lines().skip(1).findFirst().orElse("").strip() : "");
            statements.merge(key, statement, (a, b) -> a + ";\n" + b);
        }
        return statements;
    }

    /** Readable differences: per statement, the lines only in the documentation (-) and only in the migrations (+). */
    static String diff(Map<String, String> documented, Map<String, String> migrated) {
        StringBuilder out = new StringBuilder();
        TreeSet<String> keys = new TreeSet<>(documented.keySet());
        keys.addAll(migrated.keySet());
        for (String key : keys) {
            String d = documented.get(key);
            String m = migrated.get(key);
            if (d != null && d.equals(m)) {
                continue;
            }
            out.append("== ").append(key).append('\n');
            List<String> dLines = d == null ? List.of() : Arrays.asList(d.split("\n"));
            List<String> mLines = m == null ? List.of() : Arrays.asList(m.split("\n"));
            dLines.stream().filter(l -> !mLines.contains(l)).forEach(l -> out.append("- ").append(l).append('\n'));
            mLines.stream().filter(l -> !dLines.contains(l)).forEach(l -> out.append("+ ").append(l).append('\n'));
        }
        return out.toString();
    }

    /** Table, column, default and routine privileges of the platform roles, one line each, sorted. */
    static TreeSet<String> privileges(JdbcTemplate owner) {
        return new TreeSet<>(owner.queryForList("""
                SELECT 'table ' || table_name || ' ' || grantee || ' ' || privilege_type
                  FROM information_schema.role_table_grants
                 WHERE table_schema = 'public' AND grantee <> 'app_admin' AND table_name <> 'flyway_schema_history'
                UNION ALL
                SELECT 'column ' || table_name || '.' || column_name || ' ' || grantee || ' ' || privilege_type
                  FROM information_schema.column_privileges
                 WHERE table_schema = 'public' AND grantee <> 'app_admin' AND table_name <> 'flyway_schema_history'
                UNION ALL
                SELECT 'default ' || pg_get_userbyid(defaclrole) || ' '
                       || coalesce(defaclnamespace::regnamespace::text, '-') || ' ' || defaclobjtype::text || ' '
                       || array_to_string(defaclacl, ',')
                  FROM pg_default_acl
                UNION ALL
                SELECT 'routine ' || p.oid::regprocedure || ' ' || coalesce(array_to_string(p.proacl, ','), 'default')
                  FROM pg_proc p WHERE p.pronamespace = 'public'::regnamespace""", String.class));
    }
}
