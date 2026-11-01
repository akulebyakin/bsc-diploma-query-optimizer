package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.params.ParameterSynthesizer;
import io.github.akulebyakin.qopt.replay.params.SynthesizedStatement;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Focused replay (ADR 0005): each statement in captured order, once per synthesized parameter set; every result set is
 * read to the end so that fetching is measured too.
 */
public final class FocusedWorkload implements Workload {

    private final List<SynthesizedStatement> statements;

    public FocusedWorkload(List<SynthesizedStatement> statements) {
        this.statements = List.copyOf(statements);
    }

    @Override
    public WorkloadStats execute(Connection connection, RoundTripMeter meter) throws SQLException {
        int count = 0;
        long rows = 0;
        for (SynthesizedStatement st : statements) {
            try (PreparedStatement ps = connection.prepareStatement(st.sql())) {
                for (Object[] set : st.parameterSets()) {
                    bindAll(ps, set);
                    meter.beforeStatement();
                    count++;
                    try (ResultSet rs = ps.executeQuery()) {
                        rows += drain(rs);
                    }
                }
            }
        }
        return new WorkloadStats(count, 0, rows, null);
    }

    @Override
    public List<Plan> explain(Connection connection) throws SQLException {
        List<Plan> plans = new ArrayList<>();
        for (int i = 0; i < statements.size(); i++) {
            SynthesizedStatement st = statements.get(i);
            plans.add(new Plan("statement " + (i + 1), st.sql(), explain(connection, st.sql(), st.parameterSets().get(0))));
        }
        return plans;
    }

    static void bindAll(PreparedStatement ps, Object[] values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            ParameterSynthesizer.bind(ps, i + 1, values[i]);
        }
    }

    /** {@code EXPLAIN (FORMAT JSON)} of {@code sql} with the given values; returns the JSON text. */
    static String explain(Connection connection, String sql, Object[] values) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("explain (format json) " + sql)) {
            bindAll(ps, values);
            try (ResultSet rs = ps.executeQuery()) {
                StringBuilder sb = new StringBuilder();
                while (rs.next()) {
                    sb.append(rs.getString(1));
                }
                return sb.toString();
            }
        }
    }

    static long drain(ResultSet rs) throws SQLException {
        int columns = rs.getMetaData().getColumnCount();
        long rows = 0;
        while (rs.next()) {
            for (int c = 1; c <= columns; c++) {
                rs.getObject(c);
            }
            rows++;
        }
        return rows;
    }
}
