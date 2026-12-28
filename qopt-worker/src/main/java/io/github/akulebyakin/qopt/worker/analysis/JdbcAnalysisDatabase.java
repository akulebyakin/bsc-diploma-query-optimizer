package io.github.akulebyakin.qopt.worker.analysis;

import java.sql.Array;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.springframework.stereotype.Component;

/**
 * {@link AnalysisDatabase} over a plain JDBC connection to {@code qopt.analysis.jdbc-url} in the simple query mode of
 * the PostgreSQL driver (catalog query parameters are then inlined by the driver as escaped literals). Sessions are read-only
 * ({@code default_transaction_read_only}) and every statement has a timeout. {@code EXPLAIN} without {@code ANALYZE}
 * does not execute the statement; apart from one trailing {@code ;}, statements containing {@code ;} are refused, so one
 * call is one statement. The configured role should be a non-superuser with SELECT on the copy only.
 */
@Component
public class JdbcAnalysisDatabase implements AnalysisDatabase {

    private final AnalysisProperties properties;

    JdbcAnalysisDatabase(AnalysisProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean configured() {
        return properties.databaseConfigured();
    }

    @Override
    public Session open() {
        if (!configured()) {
            throw new IllegalStateException("no analysis database configured");
        }
        return openSession(properties.jdbcUrl(), properties.username(), properties.password(),
                properties.statementTimeout());
    }

    /**
     * Opens a read-only session with a statement timeout on any analysis copy: the configured URL or a copy restored
     * from a snapshot ({@link RestoredAnalysisDatabase}).
     */
    static Session openSession(String jdbcUrl, String username, String password, java.time.Duration timeout) {
        try {
            Properties info = new Properties();
            if (username != null && !username.isBlank()) {
                info.setProperty("user", username);
            }
            if (password != null && !password.isBlank()) {
                info.setProperty("password", password);
            }
            // simple query protocol: with the extended protocol the server expects values for $1..$n of a generic plan
            info.setProperty("preferQueryMode", "simple");
            Connection connection = DriverManager.getConnection(jdbcUrl, info);
            try (Statement s = connection.createStatement()) {
                s.execute("SET default_transaction_read_only = on");
                s.execute("SET statement_timeout = " + timeout.toMillis());
            }
            return new JdbcSession(connection);
        } catch (SQLException e) {
            throw new AnalysisDatabaseException("cannot connect to the analysis database", e);
        }
    }

    /** Wraps a failure on the analysis database; messages never contain SQL text of the project. */
    public static class AnalysisDatabaseException extends RuntimeException {
        AnalysisDatabaseException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Removes one trailing {@code ;}; refuses any other {@code ;} so that one call is one statement. */
    static String singleStatement(String sql) {
        String trimmed = sql.strip();
        if (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (trimmed.indexOf(';') >= 0) {
            throw new IllegalArgumentException("only a single statement can be explained");
        }
        return trimmed;
    }

    private static final class JdbcSession implements Session {

        /** First version with {@code EXPLAIN (GENERIC_PLAN)}. */
        private static final int GENERIC_PLAN_OPTION_VERSION = 16;
        private static final String PREPARED = "qopt_generic_plan";
        /** SQLState of "operator is not unique". */
        private static final String AMBIGUOUS_FUNCTION = "42725";

        private final Connection connection;

        JdbcSession(Connection connection) {
            this.connection = connection;
        }

        @Override
        public int serverMajorVersion() {
            try {
                return connection.getMetaData().getDatabaseMajorVersion();
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read the server version", e);
            }
        }

        @Override
        public String explainGenericPlan(String positionalSql) {
            String sql = singleStatement(positionalSql);
            if (serverMajorVersion() < GENERIC_PLAN_OPTION_VERSION) {
                return explainPrepared(sql);
            }
            try (Statement s = connection.createStatement();
                 ResultSet rs = s.executeQuery("EXPLAIN (GENERIC_PLAN, VERBOSE, FORMAT JSON) " + sql)) {
                return text(rs);
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("EXPLAIN failed (SQLState " + e.getSQLState() + ")", e);
            }
        }

        /**
         * The generic plan of a prepared statement, for PostgreSQL 12 to 15. It does not depend on the values, so NULL
         * stands for each. Pruning is off, because it would leave out the partitions that no NULL can be in.
         */
        private String explainPrepared(String sql) {
            try (Statement s = connection.createStatement()) {
                s.execute("SET plan_cache_mode = force_generic_plan");
                s.execute("SET enable_partition_pruning = off");
                s.execute("PREPARE " + PREPARED + " AS " + sql);
                try {
                    int parameters;
                    try (ResultSet rs = s.executeQuery("SELECT cardinality(parameter_types) FROM pg_prepared_statements"
                            + " WHERE name = '" + PREPARED + "'")) {
                        rs.next();
                        parameters = rs.getInt(1);
                    }
                    String values = parameters == 0 ? "" : "(" + String.join(", ", Collections.nCopies(parameters, "NULL"))
                            + ")";
                    try (ResultSet rs = s.executeQuery("EXPLAIN (VERBOSE, FORMAT JSON) EXECUTE " + PREPARED + values)) {
                        return text(rs);
                    }
                } finally {
                    s.execute("DEALLOCATE " + PREPARED);
                }
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("EXPLAIN failed (SQLState " + e.getSQLState() + ")", e);
            }
        }

        private static String text(ResultSet rs) throws SQLException {
            StringBuilder plan = new StringBuilder();
            while (rs.next()) {
                plan.append(rs.getString(1));
            }
            return plan.toString();
        }

        @Override
        public Optional<Table> table(String schema, String relationName) {
            String sql = """
                    SELECT c.oid, n.nspname, c.relname, c.reltuples
                    FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                    WHERE CASE WHEN ?::text IS NULL THEN c.oid = to_regclass(quote_ident(?))
                               ELSE n.nspname = ? AND c.relname = ? END""";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, schema);
                ps.setString(2, relationName);
                ps.setString(3, schema);
                ps.setString(4, relationName);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next()
                            ? Optional.of(new Table(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getDouble(4)))
                            : Optional.empty();
                }
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read table metadata", e);
            }
        }

        @Override
        public Map<String, Column> columns(long tableOid) {
            // the database default collation is resolved through pg_database; the ICU or builtin locale column is
            // datlocale/colllocale since PostgreSQL 17 and daticulocale/colliculocale before, read through to_jsonb;
            // before 15 there is no datlocprovider and the default collation is always the one of libc
            String sql = """
                    SELECT a.attname, coalesce(bt.typname, t.typname),
                           CASE WHEN a.attcollation = 0 THEN NULL
                                WHEN co.collprovider = 'd' THEN coalesce(to_jsonb(d) ->> 'datlocprovider', 'c')
                                ELSE co.collprovider::text END,
                           CASE WHEN a.attcollation = 0 THEN NULL
                                WHEN co.collprovider = 'd' THEN
                                    CASE WHEN coalesce(to_jsonb(d) ->> 'datlocprovider', 'c') = 'c' THEN d.datcollate
                                         ELSE coalesce(to_jsonb(d) ->> 'datlocale', to_jsonb(d) ->> 'daticulocale') END
                                WHEN co.collprovider = 'c' THEN co.collcollate
                                ELSE coalesce(to_jsonb(co) ->> 'colllocale', to_jsonb(co) ->> 'colliculocale') END,
                           coalesce(bt.typtype, t.typtype) = 'e',
                           array(SELECT format_type(pc.castsource, NULL) || ' AS ' || format_type(pc.casttarget, NULL)
                                 FROM pg_cast pc
                                 WHERE pc.castsource = coalesce(bt.oid, t.oid) AND pc.castcontext = 'i'
                                   AND coalesce(bt.typtype, t.typtype) = 'e'
                                 ORDER BY 1),
                           format('SELECT 1 FROM %s WHERE %I = NULL::%s', a.attrelid::regclass, a.attname,
                                  format_type(coalesce(bt.oid, t.oid), NULL)),
                           ps.most_common_freqs[1], ps.most_common_freqs[cardinality(ps.most_common_freqs)]
                    FROM pg_attribute a
                    JOIN pg_class tc ON tc.oid = a.attrelid
                    LEFT JOIN pg_stats ps ON ps.schemaname = tc.relnamespace::regnamespace::name
                                         AND ps.tablename = tc.relname AND ps.attname = a.attname AND NOT ps.inherited
                    JOIN pg_type t ON t.oid = a.atttypid
                    LEFT JOIN pg_type bt ON bt.oid = t.typbasetype AND t.typtype = 'd'
                    LEFT JOIN pg_collation co ON co.oid = a.attcollation
                    CROSS JOIN (SELECT * FROM pg_database WHERE datname = current_database()) d
                    WHERE a.attrelid = ? AND a.attnum > 0 AND NOT a.attisdropped
                    ORDER BY a.attnum""";
            Map<String, Column> columns = new LinkedHashMap<>();
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, tableOid);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        List<String> casts = strings(rs.getArray(6));
                        columns.put(rs.getString(1),
                                new Column(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                                        rs.getBoolean(5), casts.isEmpty() || accepted(rs.getString(7)) ? List.of()
                                                : List.copyOf(casts), shares(rs)));
                    }
                }
                return columns;
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read column metadata", e);
            }
        }

        private static Column.Shares shares(ResultSet rs) throws SQLException {
            Float mostCommon = rs.getObject(8, Float.class);
            return mostCommon == null ? null : new Column.Shares(mostCommon, rs.getFloat(9));
        }

        /** Whether PostgreSQL can plan the query; it is not run. */
        private boolean accepted(String query) {
            try (Statement s = connection.createStatement()) {
                s.execute("EXPLAIN " + query);
                return true;
            } catch (SQLException e) {
                return !AMBIGUOUS_FUNCTION.equals(e.getSQLState());
            }
        }

        @Override
        public List<Index> indexes(long tableOid) {
            String sql = """
                    SELECT ic.relname, am.amname, i.indisvalid, i.indpred IS NOT NULL,
                           array(SELECT a.attname
                                 FROM unnest(i.indkey[0:i.indnkeyatts - 1]) WITH ORDINALITY k(attnum, ord)
                                 LEFT JOIN pg_attribute a ON a.attrelid = i.indrelid AND a.attnum = k.attnum
                                 ORDER BY k.ord),
                           array(SELECT o.opcname
                                 FROM unnest(i.indclass) WITH ORDINALITY k(opc, ord)
                                 JOIN pg_opclass o ON o.oid = k.opc
                                 ORDER BY k.ord)
                    FROM pg_index i
                    JOIN pg_class ic ON ic.oid = i.indexrelid
                    JOIN pg_am am ON am.oid = ic.relam
                    WHERE i.indrelid = ?
                    ORDER BY ic.relname""";
            List<Index> indexes = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, tableOid);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        indexes.add(new Index(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getBoolean(4),
                                strings(rs.getArray(5)), strings(rs.getArray(6))));
                    }
                }
                return indexes;
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read index metadata", e);
            }
        }

        @Override
        public Optional<String> referencedTable(long tableOid, String column) {
            String sql = """
                    SELECT rc.relname
                    FROM pg_constraint c
                    JOIN pg_class rc ON rc.oid = c.confrelid
                    JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
                    WHERE c.contype = 'f' AND c.conrelid = ? AND cardinality(c.conkey) = 1 AND a.attname = ?
                    ORDER BY c.conname
                    LIMIT 1""";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, tableOid);
                ps.setString(2, column);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(rs.getString(1)) : Optional.empty();
                }
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read foreign keys", e);
            }
        }

        @Override
        public Optional<String> primaryKey(long tableOid) {
            String sql = """
                    SELECT a.attname
                    FROM pg_index i
                    JOIN pg_attribute a ON a.attrelid = i.indrelid AND a.attnum = i.indkey[0]
                    WHERE i.indrelid = ? AND i.indisprimary AND i.indnkeyatts = 1""";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, tableOid);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(rs.getString(1)) : Optional.empty();
                }
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read the primary key", e);
            }
        }

        @Override
        public boolean references(long tableOid, long referencedOid) {
            String sql = "SELECT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'f' AND conrelid = ?"
                    + " AND confrelid = ? AND cardinality(conkey) = 1)";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, tableOid);
                ps.setLong(2, referencedOid);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() && rs.getBoolean(1);
                }
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read foreign keys", e);
            }
        }

        @Override
        public List<ForeignKey> foreignKeysWithoutIndex() {
            // indkey counts from 0; a partial index that only leaves out NULL serves every comparison with the column
            String sql = """
                    SELECT c.conname, t.oid, n.nspname, t.relname, t.reltuples, r.relname,
                           ARRAY(SELECT a.attname::text FROM unnest(c.conkey) WITH ORDINALITY AS k (attnum, o)
                                 JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.attnum ORDER BY k.o)
                    FROM pg_constraint c
                    JOIN pg_class t ON t.oid = c.conrelid
                    JOIN pg_namespace n ON n.oid = t.relnamespace
                    JOIN pg_class r ON r.oid = c.confrelid
                    WHERE c.contype = 'f' AND c.conparentid = 0
                      AND n.nspname NOT IN ('pg_catalog', 'information_schema')
                      AND NOT EXISTS (
                          SELECT 1 FROM pg_index i
                          JOIN pg_class ic ON ic.oid = i.indexrelid
                          JOIN pg_am m ON m.oid = ic.relam
                          JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
                          WHERE i.indrelid = c.conrelid AND i.indisvalid AND m.amname IN ('btree', 'hash')
                            AND (i.indpred IS NULL OR pg_get_expr(i.indpred, i.indrelid)
                                 = '(' || quote_ident(a.attname) || ' IS NOT NULL)')
                            AND (i.indkey::int2[])[0:cardinality(c.conkey) - 1] @> c.conkey)
                    ORDER BY n.nspname, t.relname, c.conname""";
            List<ForeignKey> keys = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    keys.add(new ForeignKey(rs.getString(1),
                            new Table(rs.getLong(2), rs.getString(3), rs.getString(4), rs.getDouble(5)),
                            List.of((String[]) rs.getArray(7).getArray()), rs.getString(6)));
                }
                return keys;
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read the foreign keys", e);
            }
        }

        @Override
        public List<IndexEntry> indexCatalog() {
            String sql = """
                    SELECT n.nspname, t.relname, c.relname, i.indisprimary, i.indisunique,
                           EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conindid = i.indexrelid),
                           pg_get_indexdef(i.indexrelid),
                           concat_ws('|', c.relam, i.indnkeyatts, i.indkey::text, i.indclass::text,
                                     i.indcollation::text, i.indoption::text,
                                     coalesce(pg_get_expr(i.indexprs, i.indrelid), ''),
                                     coalesce(pg_get_expr(i.indpred, i.indrelid), ''))
                    FROM pg_index i
                    JOIN pg_class c ON c.oid = i.indexrelid
                    JOIN pg_class t ON t.oid = i.indrelid
                    JOIN pg_namespace n ON n.oid = t.relnamespace
                    WHERE i.indisvalid AND n.nspname NOT IN ('pg_catalog', 'information_schema')
                      AND n.nspname NOT LIKE 'pg\\_toast%'
                    ORDER BY n.nspname, t.relname, c.oid""";
            List<IndexEntry> entries = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(new IndexEntry(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4),
                            rs.getBoolean(5), rs.getBoolean(6), rs.getString(7), rs.getString(8)));
                }
                return entries;
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read the index catalog", e);
            }
        }

        @Override
        public void close() {
            try {
                connection.close();
            } catch (SQLException e) {
                // nothing to roll back: the session is read-only
            }
        }

        private static List<String> strings(Array array) throws SQLException {
            return Arrays.asList((String[]) array.getArray());
        }
    }
}
