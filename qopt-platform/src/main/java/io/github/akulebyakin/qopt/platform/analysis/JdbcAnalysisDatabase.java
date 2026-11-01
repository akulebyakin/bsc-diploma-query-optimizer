package io.github.akulebyakin.qopt.platform.analysis;

import java.sql.Array;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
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
 * does not execute the statement; statements containing {@code ;} are refused, so one call is one statement.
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
        try {
            Properties info = new Properties();
            if (properties.username() != null) {
                info.setProperty("user", properties.username());
            }
            if (properties.password() != null) {
                info.setProperty("password", properties.password());
            }
            // simple query protocol: with the extended protocol the server expects values for $1..$n of a generic plan
            info.setProperty("preferQueryMode", "simple");
            Connection connection = DriverManager.getConnection(properties.jdbcUrl(), info);
            try (Statement s = connection.createStatement()) {
                s.execute("SET default_transaction_read_only = on");
                s.execute("SET statement_timeout = " + properties.statementTimeout().toMillis());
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

    private static final class JdbcSession implements Session {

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
            if (positionalSql.indexOf(';') >= 0) {
                throw new IllegalArgumentException("only a single statement can be explained");
            }
            try (Statement s = connection.createStatement();
                 ResultSet rs = s.executeQuery("EXPLAIN (GENERIC_PLAN, FORMAT JSON) " + positionalSql)) {
                StringBuilder plan = new StringBuilder();
                while (rs.next()) {
                    plan.append(rs.getString(1));
                }
                return plan.toString();
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("EXPLAIN failed (SQLState " + e.getSQLState() + ")", e);
            }
        }

        @Override
        public Optional<Table> table(String relationName) {
            String sql = """
                    SELECT c.oid, n.nspname, c.relname, c.reltuples
                    FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                    WHERE c.oid = to_regclass(quote_ident(?))""";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, relationName);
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
            String sql = """
                    SELECT a.attname, format_type(a.atttypid, a.atttypmod),
                           CASE WHEN a.attcollation = 0 THEN NULL
                                WHEN co.collname = 'default'
                                    THEN (SELECT datcollate FROM pg_database WHERE datname = current_database())
                                ELSE co.collname END
                    FROM pg_attribute a LEFT JOIN pg_collation co ON co.oid = a.attcollation
                    WHERE a.attrelid = ? AND a.attnum > 0 AND NOT a.attisdropped
                    ORDER BY a.attnum""";
            Map<String, Column> columns = new LinkedHashMap<>();
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, tableOid);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        columns.put(rs.getString(1), new Column(rs.getString(1), rs.getString(2), rs.getString(3)));
                    }
                }
                return columns;
            } catch (SQLException e) {
                throw new AnalysisDatabaseException("cannot read column metadata", e);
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
