package io.github.akulebyakin.qopt.replay.workload;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

import io.github.akulebyakin.qopt.replay.measure.ReplayedQuery;
import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.params.InsertShape;
import io.github.akulebyakin.qopt.replay.params.ParameterSynthesizer;

/**
 * The same rows written one statement each ({@link Mode#ONE_BY_ONE}) or as one JDBC batch ({@link Mode#BATCH}) (ADR
 * 0063). The executor rolls every run back, so both variants write into the same table state. A batch counts as one
 * round trip for the latency model, as pgjdbc sends it in one network exchange.
 */
public final class BatchWriteWorkload implements Workload {

    public enum Mode { ONE_BY_ONE, BATCH }

    private final String sql;
    private final List<Object[]> rows;
    private final Mode mode;
    private final List<Integer> keys;
    private long written;

    public BatchWriteWorkload(String sql, List<Object[]> rows, Mode mode) {
        this(sql, rows, mode, List.of());
    }

    /**
     * @param keys positions of whole-number values that have to be unique; they continue with every execution, as a
     *             sequence would, because one run executes the workload several times before it is rolled back
     */
    public BatchWriteWorkload(String sql, List<Object[]> rows, Mode mode, List<Integer> keys) {
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("no rows to write");
        }
        if (InsertShape.of(sql).isEmpty()) {
            // the only workload that may write: one INSERT into one table, values from placeholders only
            throw new IllegalArgumentException("not a single-row INSERT with one placeholder per column: " + sql);
        }
        this.sql = sql;
        this.rows = List.copyOf(rows);
        this.mode = mode;
        this.keys = List.copyOf(keys);
    }

    @Override
    public boolean writes() {
        return true;
    }

    @Override
    public WorkloadStats execute(Connection connection, RoundTripMeter meter) throws SQLException {
        long inserted = 0;
        int statements = 0;
        ReplayedQuery query = new ReplayedQuery(mode == Mode.ONE_BY_ONE ? "insert" : "insert batch", sql);
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            if (mode == Mode.ONE_BY_ONE) {
                for (Object[] row : rows) {
                    bind(ps, row);
                    meter.beforeStatement(query);
                    statements++;
                    inserted += ps.executeUpdate();
                }
            } else {
                for (Object[] row : rows) {
                    bind(ps, row);
                    ps.addBatch();
                }
                meter.beforeStatement(query);
                statements++;
                for (int n : ps.executeBatch()) {
                    inserted += n == java.sql.Statement.SUCCESS_NO_INFO ? 1 : n;
                }
            }
        }
        written += rows.size();
        return new WorkloadStats(statements, 0, inserted, null);
    }

    private void bind(PreparedStatement ps, Object[] row) throws SQLException {
        for (int i = 0; i < row.length; i++) {
            ParameterSynthesizer.bind(ps, i + 1, keys.contains(i) ? (Long) row[i] + written : row[i]);
        }
    }
}
