package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.params.ParameterSynthesizer;
import io.github.akulebyakin.qopt.replay.params.SynthesizedStatement;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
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
                    for (int i = 0; i < set.length; i++) {
                        ParameterSynthesizer.bind(ps, i + 1, set[i]);
                    }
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
