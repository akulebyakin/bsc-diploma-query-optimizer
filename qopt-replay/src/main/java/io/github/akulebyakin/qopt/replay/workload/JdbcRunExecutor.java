package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.measure.RunExecutor;
import io.github.akulebyakin.qopt.replay.measure.RunSample;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;

/**
 * Runs a workload on one variant connection. Each run is one read-only transaction ({@code autoCommit=false} and
 * {@code readOnly=true}, so the driver sends {@code BEGIN READ ONLY} with the first statement) that is always rolled
 * back; a captured statement cannot write to the copy (security review 2026-12-21). The one exception is a
 * {@link BatchWriteWorkload} (ADR 0066), whose single-row INSERT runs in a rolled-back read-write transaction. The wall
 * time covers the workload repetitions only, not the rollback.
 */
public final class JdbcRunExecutor implements RunExecutor {

    private static final int EMPTY_QUERIES = 201;

    private final Connection connection;
    private final Workload workload;
    private final RoundTripMeter meter;

    public JdbcRunExecutor(Connection connection, Workload workload, long latencyPerStatementNanos) throws SQLException {
        this.connection = connection;
        this.workload = workload;
        this.meter = new RoundTripMeter(latencyPerStatementNanos);
        connection.setAutoCommit(false);
        // read-only unless the workload is a checked batch write (ADR 0066); every run is rolled back either way
        connection.setReadOnly(!workload.writes());
    }

    @Override
    public RunSample run(int repetitions) throws SQLException {
        meter.reset();
        return inRolledBackTransaction(() -> {
            long start = System.nanoTime();
            for (int r = 0; r < repetitions; r++) {
                workload.execute(connection, meter);
            }
            long wall = System.nanoTime() - start;
            meter.finish();
            return new RunSample(wall, meter.statements(), meter.injectedNanos(), meter.waitedNanos(),
                    meter.queries());
        });
    }

    /** One execution without latency, rolled back; used to check the workload and record what it does. */
    public WorkloadStats probe() throws SQLException {
        return inRolledBackTransaction(() -> workload.execute(connection, new RoundTripMeter(0)));
    }

    /** {@code EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)} of the workload's statements, rolled back (ADR 0044). */
    public List<Workload.Plan> explain() throws SQLException {
        return inRolledBackTransaction(() -> workload.explain(connection));
    }

    /** Median time of a query that does nothing: the part of every statement that no change can remove (ADR 0074). */
    public long emptyQueryNanos() throws SQLException {
        return inRolledBackTransaction(() -> {
            long[] nanos = new long[EMPTY_QUERIES];
            try (PreparedStatement ps = connection.prepareStatement("select 1")) {
                for (int i = 0; i < nanos.length; i++) {
                    long start = System.nanoTime();
                    ps.execute();
                    nanos[i] = System.nanoTime() - start;
                }
            }
            Arrays.sort(nanos);
            return nanos[nanos.length / 2];
        });
    }

    private interface SqlWork<T> {
        T run() throws SQLException;
    }

    private <T> T inRolledBackTransaction(SqlWork<T> work) throws SQLException {
        T result;
        try {
            result = work.run();
        } catch (SQLException | RuntimeException | Error e) {
            try {
                connection.rollback();
            } catch (SQLException rollback) {
                e.addSuppressed(rollback);
            }
            throw e;
        }
        connection.rollback();
        return result;
    }
}
