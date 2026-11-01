package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** One execution of a replayed workload on a connection. Must call {@link RoundTripMeter#beforeStatement()} per statement. */
@FunctionalInterface
public interface Workload {

    WorkloadStats execute(Connection connection, RoundTripMeter meter) throws SQLException;

    /** {@code EXPLAIN (FORMAT JSON)} of each statement with its first parameter set; empty if not supported. */
    default List<Plan> explain(Connection connection) throws SQLException {
        return List.of();
    }

    /**
     * @param label which statement, e.g. {@code statement 1} or {@code child}
     * @param sql   the explained statement
     * @param json  the plan as returned by {@code EXPLAIN (FORMAT JSON)}
     */
    record Plan(String label, String sql, String json) {
    }
}
