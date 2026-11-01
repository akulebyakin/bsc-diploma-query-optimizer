package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.measure.RunExecutor;
import io.github.akulebyakin.qopt.replay.measure.RunSample;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Runs a workload on one variant connection. Each run is one transaction ({@code autoCommit=false}, so the driver sends
 * {@code BEGIN} with the first statement) that is always rolled back. The wall time covers the workload repetitions
 * only, not the rollback.
 */
public final class JdbcRunExecutor implements RunExecutor {

    private final Connection connection;
    private final Workload workload;
    private final RoundTripMeter meter;

    public JdbcRunExecutor(Connection connection, Workload workload, long latencyPerStatementNanos) throws SQLException {
        this.connection = connection;
        this.workload = workload;
        this.meter = new RoundTripMeter(latencyPerStatementNanos);
        connection.setAutoCommit(false);
    }

    @Override
    public RunSample run(int repetitions) throws SQLException {
        meter.reset();
        try {
            long start = System.nanoTime();
            for (int r = 0; r < repetitions; r++) {
                workload.execute(connection, meter);
            }
            long wall = System.nanoTime() - start;
            return new RunSample(wall, meter.statements(), meter.injectedNanos(), meter.waitedNanos());
        } finally {
            connection.rollback();
        }
    }

    /** One execution without latency, rolled back; used to check the workload and record what it does. */
    public WorkloadStats probe() throws SQLException {
        try {
            return workload.execute(connection, new RoundTripMeter(0));
        } finally {
            connection.rollback();
        }
    }
}
