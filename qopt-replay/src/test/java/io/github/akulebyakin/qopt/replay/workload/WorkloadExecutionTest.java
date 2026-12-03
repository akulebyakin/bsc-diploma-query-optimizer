package io.github.akulebyakin.qopt.replay.workload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.params.SqlNull;
import io.github.akulebyakin.qopt.replay.params.SynthesizedStatement;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.Mode;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * Execution of the replay workloads against a mocked JDBC connection (the external boundary): which statements are
 * sent, how often, with which ids, and what is counted. The N+1 example follows PetClinic: one parent statement per
 * owner returns that owner's pets, and the child statement loads the visits of one pet.
 */
class WorkloadExecutionTest {

    private static final String PARENT = "select p.id, p.name from pets p where p.owner_id = ?";
    private static final String CHILD = "select v.id from visits v where v.pet_id = ?";
    private static final String ANY = "select v.id from visits v where v.pet_id = any (?)";
    private static final String IN = "select v.id from visits v where v.pet_id in (?)";

    /** Result set over fixed rows; columns are labelled and typed for {@code findColumn} and the metadata. */
    static ResultSet rows(String[] labels, String[] types, Object[][] rows) throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        ResultSetMetaData meta = mock(ResultSetMetaData.class);
        when(meta.getColumnCount()).thenReturn(labels.length);
        when(meta.getColumnTypeName(anyInt())).thenAnswer(inv -> types[(int) inv.getArgument(0) - 1]);
        when(rs.getMetaData()).thenReturn(meta);
        when(rs.findColumn(anyString())).thenAnswer(inv -> List.of(labels).indexOf((String) inv.getArgument(0)) + 1);
        int[] cursor = {-1};
        when(rs.next()).thenAnswer(inv -> ++cursor[0] < rows.length);
        when(rs.getObject(anyInt())).thenAnswer(inv -> rows[cursor[0]][(int) inv.getArgument(0) - 1]);
        return rs;
    }

    /** A statement whose every execution returns a fresh result set over {@code n} single-column rows. */
    static PreparedStatement returning(int n) throws SQLException {
        PreparedStatement ps = mock(PreparedStatement.class);
        Object[][] data = new Object[n][];
        for (int i = 0; i < n; i++) {
            data[i] = new Object[] {i};
        }
        when(ps.executeQuery()).thenAnswer(inv -> rows(new String[] {"id"}, new String[] {"int4"}, data));
        return ps;
    }

    /** Parent statement returning, per execution, the pets of the next owner. */
    static PreparedStatement parent(String type, Object[]... petIdsPerOwner) throws SQLException {
        PreparedStatement ps = mock(PreparedStatement.class);
        int[] execution = {0};
        when(ps.executeQuery()).thenAnswer(inv -> {
            Object[] ids = petIdsPerOwner[execution[0]++];
            Object[][] data = new Object[ids.length][];
            for (int i = 0; i < ids.length; i++) {
                data[i] = new Object[] {ids[i], "pet" + i};
            }
            return rows(new String[] {"id", "name"}, new String[] {type, "varchar"}, data);
        });
        return ps;
    }

    private static SynthesizedStatement parentStatement(int owners) {
        Object[][] sets = new Object[owners][];
        for (int i = 0; i < owners; i++) {
            sets[i] = new Object[] {10 + i};
        }
        return new SynthesizedStatement(PARENT, List.of(sets), List.of("$1: owners.id sampled value"), List.of(), "d");
    }

    @Test
    void beforeSendsOneChildStatementPerDistinctIdInFirstSeenOrder() throws SQLException {
        Connection c = mock(Connection.class);
        // owner 10 has pets 3, 1, 3 (duplicate row from a join) and a null id; owner 11 has none
        PreparedStatement parentPs = parent("int4", new Object[] {3, 1, 3, null}, new Object[] {});
        PreparedStatement childPs = returning(2);
        when(c.prepareStatement(PARENT)).thenReturn(parentPs);
        when(c.prepareStatement(CHILD)).thenReturn(childPs);
        RoundTripMeter meter = new RoundTripMeter(0);

        WorkloadStats stats = new NPlusOneWorkload(parentStatement(2), "id", CHILD, ANY, BatchForm.ANY_ARRAY,
                Mode.BEFORE).execute(c, meter);

        InOrder order = inOrder(parentPs, childPs);
        order.verify(parentPs).setObject(1, 10);
        order.verify(childPs).setObject(1, 3);
        order.verify(childPs).setObject(1, 1);
        order.verify(parentPs).setObject(1, 11);
        verify(childPs, times(2)).executeQuery();
        // 2 parent statements + 2 child statements; rows: 4 + 0 parent rows, 2 x 2 child rows
        assertThat(stats.statements()).isEqualTo(4);
        assertThat(stats.childStatements()).isEqualTo(2);
        assertThat(stats.rows()).isEqualTo(8);
        assertThat(meter.statements()).isEqualTo(4);
        assertThat(stats.keysDigest()).hasSize(64);
    }

    @Test
    void afterAnyArraySendsOneArrayStatementPerParentExecutionWithTheSameIds() throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement parentPs = parent("serial", new Object[] {3, 1, 3}, new Object[] {});
        PreparedStatement batchPs = returning(5);
        Array array = mock(Array.class);
        when(c.prepareStatement(PARENT)).thenReturn(parentPs);
        when(c.prepareStatement(ANY)).thenReturn(batchPs);
        when(c.createArrayOf(anyString(), any(Object[].class))).thenReturn(array);
        RoundTripMeter meter = new RoundTripMeter(0);

        WorkloadStats stats = new NPlusOneWorkload(parentStatement(2), "id", CHILD, ANY, BatchForm.ANY_ARRAY,
                Mode.AFTER).execute(c, meter);

        // serial is mapped to its storage type, the ids are the distinct ones in first-seen order
        verify(c).createArrayOf("int4", new Object[] {3, 1});
        verify(batchPs).setArray(1, array);
        // the owner without pets sends no batch statement
        verify(batchPs, times(1)).executeQuery();
        verify(c, never()).prepareStatement(CHILD);
        assertThat(stats.statements()).isEqualTo(3);
        assertThat(stats.childStatements()).isEqualTo(1);
        assertThat(stats.rows()).isEqualTo(3 + 5);
        assertThat(meter.statements()).isEqualTo(3);
    }

    @Test
    void beforeAndAfterReadTheSameIdsSoTheirDigestsAreEqual() throws SQLException {
        WorkloadStats before = run(Mode.BEFORE, BatchForm.ANY_ARRAY);
        WorkloadStats after = run(Mode.AFTER, BatchForm.ANY_ARRAY);
        WorkloadStats afterIn = run(Mode.AFTER, BatchForm.IN_LIST);
        assertThat(after.keysDigest()).isEqualTo(before.keysDigest());
        assertThat(afterIn.keysDigest()).isEqualTo(before.keysDigest());
        assertThat(before.statements()).isEqualTo(1 + 3);
        assertThat(after.statements()).isEqualTo(1 + 1);
    }

    private static WorkloadStats run(Mode mode, BatchForm form) throws SQLException {
        Connection c = mock(Connection.class);
        when(c.prepareStatement(PARENT)).thenAnswer(inv -> parent("int8", new Object[] {5L, 6L, 7L}));
        PreparedStatement child = returning(1);
        when(c.prepareStatement(anyString())).thenAnswer(inv -> PARENT.equals(inv.getArgument(0))
                ? parent("int8", new Object[] {5L, 6L, 7L}) : child);
        when(c.createArrayOf(anyString(), any(Object[].class))).thenReturn(mock(Array.class));
        return new NPlusOneWorkload(parentStatement(1), "id", CHILD, form == BatchForm.ANY_ARRAY ? ANY : IN, form,
                mode).execute(c, new RoundTripMeter(0));
    }

    @Test
    void afterInListPreparesOneStatementWithAPlaceholderPerId() throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement parentPs = parent("int8", new Object[] {5L, 6L, 5L, 7L});
        PreparedStatement batchPs = returning(4);
        String expanded = "select v.id from visits v where v.pet_id in (?, ?, ?)";
        when(c.prepareStatement(PARENT)).thenReturn(parentPs);
        when(c.prepareStatement(expanded)).thenReturn(batchPs);

        WorkloadStats stats = new NPlusOneWorkload(parentStatement(1), "id", CHILD, IN, BatchForm.IN_LIST,
                Mode.AFTER).execute(c, new RoundTripMeter(0));

        InOrder order = inOrder(batchPs);
        order.verify(batchPs).setObject(1, 5L);
        order.verify(batchPs).setObject(2, 6L);
        order.verify(batchPs).setObject(3, 7L);
        verify(batchPs).close();
        assertThat(stats.statements()).isEqualTo(2);
        assertThat(stats.childStatements()).isEqualTo(1);
        assertThat(stats.rows()).isEqualTo(4 + 4);
    }

    @Test
    void explainShowsTheParentAndTheVariantStatementForTheFirstSet() throws SQLException {
        Connection c = mock(Connection.class);
        when(c.prepareStatement(PARENT)).thenAnswer(inv -> parent("int4", new Object[] {3, 4}));
        PreparedStatement explain = mock(PreparedStatement.class);
        when(explain.executeQuery()).thenAnswer(inv -> rows(new String[] {"QUERY PLAN"}, new String[] {"json"},
                new Object[][] {{"[{\"Plan\": {}}]"}}));
        when(c.prepareStatement(org.mockito.ArgumentMatchers.startsWith("explain (analyze, buffers, format json) ")))
                .thenReturn(explain);
        // getString is used for the plan text
        when(explain.executeQuery()).thenAnswer(inv -> {
            ResultSet rs = rows(new String[] {"QUERY PLAN"}, new String[] {"json"}, new Object[][] {{"plan"}});
            when(rs.getString(1)).thenReturn("[{\"Plan\": {}}]");
            return rs;
        });
        when(c.createArrayOf(anyString(), any(Object[].class))).thenReturn(mock(Array.class));

        List<Workload.Plan> before = new NPlusOneWorkload(parentStatement(1), "id", CHILD, ANY, BatchForm.ANY_ARRAY,
                Mode.BEFORE).explain(c);
        List<Workload.Plan> after = new NPlusOneWorkload(parentStatement(1), "id", CHILD, IN, BatchForm.IN_LIST,
                Mode.AFTER).explain(c);
        List<Workload.Plan> afterAny = new NPlusOneWorkload(parentStatement(1), "id", CHILD, ANY,
                BatchForm.ANY_ARRAY, Mode.AFTER).explain(c);

        assertThat(before).extracting(Workload.Plan::label).containsExactly("parent", "child");
        assertThat(before.get(1).sql()).isEqualTo(CHILD);
        assertThat(after).extracting(Workload.Plan::sql)
                .containsExactly(PARENT, "select v.id from visits v where v.pet_id in (?, ?)");
        assertThat(afterAny).extracting(Workload.Plan::label).containsExactly("parent", "batch");
        assertThat(before.get(0).json()).isEqualTo("[{\"Plan\": {}}]");
    }

    @Test
    void explainWithoutParentRowsHasOnlyTheParentPlan() throws SQLException {
        Connection c = mock(Connection.class);
        when(c.prepareStatement(PARENT)).thenAnswer(inv -> parent("int4", new Object[] {}));
        PreparedStatement explain = mock(PreparedStatement.class);
        when(explain.executeQuery()).thenAnswer(inv -> rows(new String[] {"QUERY PLAN"}, new String[] {"json"},
                new Object[][] {}));
        when(c.prepareStatement(org.mockito.ArgumentMatchers.startsWith("explain"))).thenReturn(explain);

        assertThat(new NPlusOneWorkload(parentStatement(1), "id", CHILD, ANY, BatchForm.ANY_ARRAY, Mode.BEFORE)
                .explain(c)).extracting(Workload.Plan::label).containsExactly("parent");
    }

    @Test
    void focusedWorkloadRunsEveryStatementOncePerSetAndReadsAllRows() throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement first = returning(3);
        PreparedStatement second = returning(1);
        when(c.prepareStatement("select 1 where ? = ?")).thenReturn(first);
        when(c.prepareStatement("select 2 where ? is null")).thenReturn(second);
        SynthesizedStatement a = new SynthesizedStatement("select 1 where ? = ?",
                List.of(new Object[] {1, 2}, new Object[] {3, 4}), List.of(), List.of(), "a");
        SynthesizedStatement b = new SynthesizedStatement("select 2 where ? is null",
                List.<Object[]>of(new Object[] {new SqlNull(Types.INTEGER)}), List.of(), List.of(), "b");
        RoundTripMeter meter = new RoundTripMeter(0);

        WorkloadStats stats = new FocusedWorkload(List.of(a, b)).execute(c, meter);

        InOrder order = inOrder(first);
        order.verify(first).setObject(1, 1);
        order.verify(first).setObject(2, 2);
        order.verify(first).setObject(1, 3);
        order.verify(first).setObject(2, 4);
        verify(second).setNull(1, Types.INTEGER);
        verify(first).close();
        verify(second).close();
        assertThat(stats).isEqualTo(new WorkloadStats(3, 0, 3 + 3 + 1, null));
        assertThat(meter.statements()).isEqualTo(3);
    }

    @Test
    void focusedWorkloadExplainsEachStatementWithItsFirstSet() throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement explain = mock(PreparedStatement.class);
        when(explain.executeQuery()).thenAnswer(inv -> {
            ResultSet rs = rows(new String[] {"QUERY PLAN"}, new String[] {"json"}, new Object[][] {{"x"}});
            when(rs.getString(1)).thenReturn("[{}]");
            return rs;
        });
        when(c.prepareStatement("explain (analyze, buffers, format json) select 1 where ? = 1")).thenReturn(explain);
        SynthesizedStatement a = new SynthesizedStatement("select 1 where ? = 1",
                List.of(new Object[] {7}, new Object[] {8}), List.of(), List.of(), "a");

        List<Workload.Plan> plans = new FocusedWorkload(List.of(a)).explain(c);

        assertThat(plans).containsExactly(new Workload.Plan("statement 1", "select 1 where ? = 1", "[{}]"));
        verify(explain).setObject(1, 7);
        verify(explain, never()).setObject(1, 8);
    }

    @Test
    void constructorRejectsATemplateOfTheWrongForm() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new NPlusOneWorkload(parentStatement(1), "id",
                CHILD, IN, BatchForm.ANY_ARRAY, Mode.AFTER)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void keysDigestDependsOnTheIdsAndOnTheirGroupingByParentExecution() throws SQLException {
        assertThat(digest(new Object[] {3})).isNotEqualTo(digest(new Object[] {4}));
        // ids 1 and 2 from one parent execution, or one id from each of two executions
        assertThat(digest(new Object[] {1, 2}, new Object[] {})).isNotEqualTo(digest(new Object[] {1}, new Object[] {2}));
        // the empty string id and no id differ too
        assertThat(digest(new Object[] {""})).isNotEqualTo(digest(new Object[] {}));
    }

    private static String digest(Object[]... idsPerOwner) throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement parentPs = parent("int4", idsPerOwner);
        when(c.prepareStatement(PARENT)).thenReturn(parentPs);
        PreparedStatement child = returning(0);
        when(c.prepareStatement(CHILD)).thenReturn(child);
        return new NPlusOneWorkload(parentStatement(idsPerOwner.length), "id", CHILD, ANY, BatchForm.ANY_ARRAY,
                Mode.BEFORE).execute(c, new RoundTripMeter(0)).keysDigest();
    }

    @Test
    void inListBatchIsCountedByTheMeterAndEveryColumnIsRead() throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement parentPs = parent("int8", new Object[] {5L, 6L});
        when(c.prepareStatement(PARENT)).thenReturn(parentPs);
        ResultSet twoColumns = rows(new String[] {"id", "pet_id"}, new String[] {"int4", "int8"},
                new Object[][] {{1, 5L}, {2, 6L}});
        PreparedStatement batchPs = mock(PreparedStatement.class);
        when(batchPs.executeQuery()).thenReturn(twoColumns);
        when(c.prepareStatement("select v.id from visits v where v.pet_id in (?, ?)")).thenReturn(batchPs);
        RoundTripMeter meter = new RoundTripMeter(0);

        new NPlusOneWorkload(parentStatement(1), "id", CHILD, IN, BatchForm.IN_LIST, Mode.AFTER).execute(c, meter);

        assertThat(meter.statements()).isEqualTo(2);
        // fetching is measured: both columns of both rows are read
        verify(twoColumns, times(2)).getObject(1);
        verify(twoColumns, times(2)).getObject(2);
    }

    @Test
    void parentRowsAreReadCompletelyAndExplainBindsTheFirstSet() throws SQLException {
        Connection c = mock(Connection.class);
        ResultSet parentRows = rows(new String[] {"id", "name"}, new String[] {"int4", "varchar"},
                new Object[][] {{3, "a"}});
        PreparedStatement parentPs = mock(PreparedStatement.class);
        when(parentPs.executeQuery()).thenReturn(parentRows);
        when(c.prepareStatement(PARENT)).thenReturn(parentPs);
        PreparedStatement explain = mock(PreparedStatement.class);
        when(explain.executeQuery()).thenAnswer(inv -> rows(new String[] {"QUERY PLAN"}, new String[] {"json"},
                new Object[][] {}));
        when(c.prepareStatement(org.mockito.ArgumentMatchers.startsWith("explain"))).thenReturn(explain);

        new NPlusOneWorkload(parentStatement(1), "id", CHILD, ANY, BatchForm.ANY_ARRAY, Mode.BEFORE).explain(c);

        verify(parentPs).setObject(1, 10);
        verify(parentRows).getObject(2);
    }

    @Test
    void batchSizeSplitsTheIdsOfOneParentExecutionIntoConsecutiveBatches() throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement parentPs = parent("int4", new Object[] {1, 2, 3, 4, 5});
        PreparedStatement batchPs = returning(1);
        when(c.prepareStatement(PARENT)).thenReturn(parentPs);
        when(c.prepareStatement(ANY)).thenReturn(batchPs);
        when(c.createArrayOf(anyString(), any(Object[].class))).thenReturn(mock(Array.class));
        RoundTripMeter meter = new RoundTripMeter(0);

        WorkloadStats stats = new NPlusOneWorkload(parentStatement(1), NPlusOneWorkload.KeyColumn.label("id"), CHILD,
                ANY, BatchForm.ANY_ARRAY, 2, Mode.AFTER).execute(c, meter);

        InOrder order = inOrder(c);
        order.verify(c).createArrayOf("int4", new Object[] {1, 2});
        order.verify(c).createArrayOf("int4", new Object[] {3, 4});
        order.verify(c).createArrayOf("int4", new Object[] {5});
        assertThat(stats.statements()).isEqualTo(1 + 3);
        assertThat(stats.childStatements()).isEqualTo(3);
        assertThat(meter.statements()).isEqualTo(4);
        // the digest depends on the ids, not on how they are batched
        assertThat(stats.keysDigest()).isEqualTo(new NPlusOneWorkload(parentStatement(1), "id", CHILD, ANY,
                BatchForm.ANY_ARRAY, Mode.AFTER).execute(oneParent(new Object[] {1, 2, 3, 4, 5}), meter).keysDigest());
    }

    @Test
    void batchSizeAppliesToTheInListFormToo() throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement parentPs = parent("int4", new Object[] {1, 2, 3});
        when(c.prepareStatement(PARENT)).thenReturn(parentPs);
        PreparedStatement two = returning(0);
        PreparedStatement one = returning(0);
        when(c.prepareStatement("select v.id from visits v where v.pet_id in (?, ?)")).thenReturn(two);
        when(c.prepareStatement("select v.id from visits v where v.pet_id in (?)")).thenReturn(one);

        WorkloadStats stats = new NPlusOneWorkload(parentStatement(1), NPlusOneWorkload.KeyColumn.label("id"), CHILD,
                IN, BatchForm.IN_LIST, 2, Mode.AFTER).execute(c, new RoundTripMeter(0));

        verify(two).setObject(1, 1);
        verify(two).setObject(2, 2);
        verify(one).setObject(1, 3);
        assertThat(stats.childStatements()).isEqualTo(2);
    }

    @Test
    void keyColumnByTableTakesTheColumnOfThatTableWhenLabelsRepeat() throws SQLException {
        // PetClinic's pets statement: select p1_0.owner_id, p1_0.id, ..., t1_0.id ... left join types t1_0
        ResultSet rs = mock(ResultSet.class);
        ResultSetMetaData meta = mock(ResultSetMetaData.class);
        when(rs.getMetaData()).thenReturn(meta);
        when(meta.getColumnCount()).thenReturn(3);
        String[][] columns = {{"pets", "owner_id"}, {"types", "id"}, {"pets", "id"}};
        when(meta.getTableName(anyInt())).thenAnswer(inv -> columns[(int) inv.getArgument(0) - 1][0]);
        when(meta.getColumnName(anyInt())).thenAnswer(inv -> columns[(int) inv.getArgument(0) - 1][1]);

        assertThat(new NPlusOneWorkload.KeyColumn("pets", "id").indexIn(rs)).isEqualTo(3);
        assertThat(new NPlusOneWorkload.KeyColumn("PETS", "ID").indexIn(rs)).isEqualTo(3);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new NPlusOneWorkload.KeyColumn("owners", "id")
                .indexIn(rs)).isInstanceOf(SQLException.class).hasMessageContaining("owners.id");
        assertThat(NPlusOneWorkload.KeyColumn.label("id")).hasToString("id");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> NPlusOneWorkload.KeyColumn.label(" "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negativeBatchSizeIsRejected() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new NPlusOneWorkload(parentStatement(1),
                NPlusOneWorkload.KeyColumn.label("id"), CHILD, ANY, BatchForm.ANY_ARRAY, -1, Mode.AFTER))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Connection oneParent(Object[] ids) throws SQLException {
        Connection c = mock(Connection.class);
        PreparedStatement parentPs = parent("int4", ids);
        when(c.prepareStatement(PARENT)).thenReturn(parentPs);
        PreparedStatement batchPs = returning(1);
        when(c.prepareStatement(ANY)).thenReturn(batchPs);
        when(c.createArrayOf(anyString(), any(Object[].class))).thenReturn(mock(Array.class));
        return c;
    }
}
