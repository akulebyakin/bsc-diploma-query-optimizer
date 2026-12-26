package io.github.akulebyakin.qopt.compare;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Content of a database as sums of hashes: the number of rows of every table, one sum per column and one over whole
 * rows. The difference of two states says which columns the rows that were added, changed or deleted touched, without
 * reading a value into this process (ADR 0093). The order of rows does not matter.
 */
final class DatabaseState {

    private final Map<String, BigDecimal> sums;

    private DatabaseState(Map<String, BigDecimal> sums) {
        this.sums = sums;
    }

    /** Tables (without {@code public.}) with their columns, ignored ones left out. */
    static Map<String, SortedSet<String>> columns(Connection c, IgnoredFields ignored) throws SQLException {
        Map<String, SortedSet<String>> tables = new TreeMap<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("""
                select case when n.nspname = 'public' then '' else n.nspname || '.' end || t.relname, a.attname
                from pg_class t
                join pg_namespace n on n.oid = t.relnamespace
                left join pg_attribute a on a.attrelid = t.oid and a.attnum > 0 and not a.attisdropped
                where t.relkind in ('r', 'p') and not t.relispartition
                  and n.nspname not like 'pg\\_%' and n.nspname <> 'information_schema'
                """)) {
            while (rs.next()) {
                SortedSet<String> columns = tables.computeIfAbsent(rs.getString(1), t -> new TreeSet<>());
                String column = rs.getString(2);
                if (column != null && !ignored.contains(column)) {
                    columns.add(column);
                }
            }
        }
        return tables;
    }

    /** What both schemas have: only that can be compared when the new version has changed the schema. */
    static Map<String, SortedSet<String>> common(Map<String, SortedSet<String>> a, Map<String, SortedSet<String>> b) {
        Map<String, SortedSet<String>> common = new TreeMap<>();
        a.forEach((table, columns) -> {
            if (b.containsKey(table)) {
                SortedSet<String> both = new TreeSet<>(columns);
                both.retainAll(b.get(table));
                common.put(table, both);
            }
        });
        return common;
    }

    static DatabaseState read(Connection c, Map<String, SortedSet<String>> tables) throws SQLException {
        Map<String, BigDecimal> sums = new TreeMap<>();
        for (Map.Entry<String, SortedSet<String>> t : tables.entrySet()) {
            String table = t.getKey();
            List<String> names = new ArrayList<>(List.of(table + ": rows"));
            StringBuilder sql = new StringBuilder("select count(*)");
            List<String> quoted = new ArrayList<>();
            for (String column : t.getValue()) {
                names.add(table + "." + column);
                quoted.add(quote(column));
                sql.append(", coalesce(sum(hashtextextended(").append(quote(column)).append("::text, 0)::numeric), 0)")
                        // null has no hash, so it is counted by itself
                        .append(" + count(*) filter (where ").append(quote(column)).append(" is null)");
            }
            if (!quoted.isEmpty()) {
                names.add(table + ": combination of values");
                sql.append(", coalesce(sum(hashtextextended(row(").append(String.join(", ", quoted))
                        .append(")::text, 0)::numeric), 0)");
            }
            sql.append(" from ").append(quoteTable(table));
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql.toString())) {
                rs.next();
                for (int i = 0; i < names.size(); i++) {
                    sums.put(names.get(i), rs.getBigDecimal(i + 1));
                }
            }
        }
        return new DatabaseState(sums);
    }

    /** What changed since an earlier state of the same database: name to a number that stands for the change. */
    Map<String, String> since(DatabaseState earlier) {
        Map<String, String> changes = new TreeMap<>();
        sums.forEach((name, sum) -> {
            BigDecimal change = sum.subtract(earlier.sums.getOrDefault(name, BigDecimal.ZERO));
            if (change.signum() != 0) {
                changes.put("database " + name, change.toPlainString());
            }
        });
        return changes;
    }

    private static String quoteTable(String table) {
        int dot = table.indexOf('.');
        return dot < 0 ? "public." + quote(table) : quote(table.substring(0, dot)) + "." + quote(table.substring(dot + 1));
    }

    private static String quote(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }
}
