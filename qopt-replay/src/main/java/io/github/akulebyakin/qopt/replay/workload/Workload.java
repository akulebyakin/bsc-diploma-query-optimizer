package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;

import java.sql.Connection;
import java.sql.SQLException;

/** One execution of a replayed workload on a connection. Must call {@link RoundTripMeter#beforeStatement()} per statement. */
@FunctionalInterface
public interface Workload {

    WorkloadStats execute(Connection connection, RoundTripMeter meter) throws SQLException;
}
