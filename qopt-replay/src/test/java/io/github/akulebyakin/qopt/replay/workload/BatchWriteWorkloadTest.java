package io.github.akulebyakin.qopt.replay.workload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.params.SqlNull;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Method W (ADR 0066): the same rows one by one or as one batch, against a mocked JDBC connection. */
class BatchWriteWorkloadTest {

    static final String SQL = "insert into visits (pet_id, description) values (?, ?)";
    static final List<Object[]> ROWS = List.of(new Object[] {1, "a"}, new Object[] {2, new SqlNull(Types.VARCHAR)},
            new Object[] {3, "c"});

    @Test
    void oneByOneSendsOneStatementPerRow() throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);
        when(c.prepareStatement(anyString())).thenReturn(ps);
        when(ps.executeUpdate()).thenReturn(1);
        RoundTripMeter meter = new RoundTripMeter(0);

        WorkloadStats stats = new BatchWriteWorkload(SQL, ROWS, BatchWriteWorkload.Mode.ONE_BY_ONE).execute(c, meter);

        assertThat(stats).isEqualTo(new WorkloadStats(3, 0, 3, null));
        assertThat(meter.statements()).isEqualTo(3);
        verify(ps, times(3)).executeUpdate();
        verify(ps).setNull(2, Types.VARCHAR);
        verify(ps, never()).executeBatch();
    }

    @Test
    void aBatchIsOneRoundTripForTheSameRows() throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);
        when(c.prepareStatement(anyString())).thenReturn(ps);
        when(ps.executeBatch()).thenReturn(new int[] {1, Statement.SUCCESS_NO_INFO, 1});
        RoundTripMeter meter = new RoundTripMeter(0);

        WorkloadStats stats = new BatchWriteWorkload(SQL, ROWS, BatchWriteWorkload.Mode.BATCH).execute(c, meter);

        assertThat(stats).isEqualTo(new WorkloadStats(1, 0, 3, null));
        assertThat(meter.statements()).isEqualTo(1);
        verify(ps, times(3)).addBatch();
        verify(ps, never()).executeUpdate();
    }

    @Test
    void onlyACheckedInsertMayWriteEveryOtherWorkloadIsReadOnly() {
        // security review 2026-12-21: replay runs are read-only; a batch write is the one exception (ADR 0066)
        assertThat(new BatchWriteWorkload(SQL, ROWS, BatchWriteWorkload.Mode.BATCH).writes()).isTrue();
        assertThatThrownBy(() -> new BatchWriteWorkload("delete from visits where id = ?", ROWS,
                BatchWriteWorkload.Mode.BATCH)).isInstanceOf(IllegalArgumentException.class);
        Workload reader = (c, meter) -> new WorkloadStats(0, 0, 0, null);
        assertThat(reader.writes()).isFalse();
    }
}
