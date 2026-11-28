package io.github.akulebyakin.qopt.replay.params;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * The sampling step of {@link ParameterSynthesizer#synthesize}: which query is sent to the snapshot, and how the
 * returned tuples are spread over the parameter sets. The JDBC connection is the external boundary and is mocked; each
 * statement text is answered with fixed rows.
 */
class ParameterSynthesizerSamplingTest {

    private static final SynthesisConfig THREE_SETS = new SynthesisConfig(3, 42, 3);

    private static ParamShape value(int index) {
        return new ParamShape(index, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false);
    }

    private static ParamShape text(int index, boolean trailingWildcard) {
        return new ParamShape(index, "VARCHAR", false, LengthBucket.UP_TO_32, false, trailingWildcard);
    }

    /** A connection that answers each statement text with its rows; records the statements it prepared. */
    private static final class Snapshot {
        final Connection connection = mock(Connection.class);
        final Map<String, PreparedStatement> statements = new HashMap<>();

        Snapshot answer(String sql, Object[]... rows) throws SQLException {
            PreparedStatement ps = mock(PreparedStatement.class);
            ResultSet rs = resultSet(rows);
            when(ps.executeQuery()).thenReturn(rs);
            when(connection.prepareStatement(sql)).thenReturn(ps);
            statements.put(sql, ps);
            return this;
        }

        PreparedStatement statement(String sql) {
            return statements.get(sql);
        }
    }

    static ResultSet resultSet(Object[]... rows) throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        int[] cursor = {-1};
        when(rs.next()).thenAnswer(inv -> ++cursor[0] < rows.length);
        when(rs.getObject(anyInt())).thenAnswer(inv -> rows[cursor[0]][(int) inv.getArgument(0) - 1]);
        return rs;
    }

    private static String sampleSql(String table, String... columns) {
        String list = String.join(", ", columns);
        List<String> notNull = new ArrayList<>();
        for (String c : columns) {
            notNull.add(c + " is not null");
        }
        return "select " + list + " from (select distinct " + list + " from " + table + " where "
                + String.join(" and ", notNull) + ") d order by md5(d::text || ?), d::text limit ?";
    }

    @Test
    void columnsOfOneTableAreSampledAsTuplesWithTheSeedAndTheNeededCount() throws SQLException {
        String sql = "select * from owners o where o.city = ? and o.id = ?";
        String sample = sampleSql("\"owners\"", "\"city\"", "\"id\"");
        Snapshot db = new Snapshot().answer(sample,
                new Object[] {"Madison", 1}, new Object[] {"Monona", 2}, new Object[] {"Waunakee", 3});

        SynthesizedStatement s = ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(text(1, false), value(2))), THREE_SETS);

        PreparedStatement ps = db.statement(sample);
        verify(ps).setString(1, ":42");
        verify(ps).setInt(2, 3); // 3 sets x 1 occurrence
        assertThat(s.sql()).isEqualTo(sql);
        // values of one set come from the same row
        assertThat(s.parameterSets()).containsExactly(
                new Object[] {"Madison", 1}, new Object[] {"Monona", 2}, new Object[] {"Waunakee", 3});
        assertThat(s.notes()).isEmpty();
        assertThat(s.bindings()).hasSize(2);
        assertThat(s.valuesDigest()).isEqualTo(ParameterSynthesizer.digest(new Object[][] {
                {"Madison", 1}, {"Monona", 2}, {"Waunakee", 3}}));
    }

    @Test
    void fewerDistinctValuesThanNeededAreReusedCyclicallyAndNoted() throws SQLException {
        String sql = "select * from pets p where p.owner_id = ?";
        String sample = sampleSql("\"pets\"", "\"owner_id\"");
        Snapshot db = new Snapshot().answer(sample, new Object[] {7}, new Object[] {9});

        SynthesizedStatement s = ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(value(1))), THREE_SETS);

        assertThat(s.parameterSets()).containsExactly(new Object[] {7}, new Object[] {9}, new Object[] {7});
        assertThat(s.notes()).singleElement().asString()
                .contains("\"pets\"").contains("only 2 distinct values for 3 needed").contains("reused cyclically");
    }

    @Test
    void anInListTakesDistinctRowsPerOccurrence() throws SQLException {
        // three placeholders in one IN list: each set needs three rows, so 2 sets need 6
        String sql = "select * from visits v where v.pet_id in (?, ?, ?)";
        String sample = sampleSql("\"visits\"", "\"pet_id\"");
        Object[][] rows = new Object[7][];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new Object[] {100 + i};
        }
        Snapshot db = new Snapshot().answer(sample, rows);

        SynthesizedStatement s = ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(value(1), value(2), value(3))), new SynthesisConfig(2, 1, 3));

        verify(db.statement(sample)).setInt(2, 6);
        // set s, occurrence k uses row s * 3 + k
        assertThat(s.parameterSets()).containsExactly(new Object[] {100, 101, 102}, new Object[] {103, 104, 105});
    }

    @Test
    void likeValuesAreEscapedPrefixesOrEscapedWholeValues() throws SQLException {
        String sql = "select * from owners o where o.last_name like ? and o.city like ?";
        String sample = sampleSql("\"owners\"", "\"last_name\"", "\"city\"");
        Snapshot db = new Snapshot().answer(sample, new Object[] {"Mc_Davis", "50%_off"});

        SynthesizedStatement s = ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(text(1, true), text(2, false))), new SynthesisConfig(1, 1, 3));

        // $1: a prefix of 3 characters, escaped (the bucket UP_TO_32 clamps 3 to at least 8: "Mc_Davis" is used
        // whole); $2: no wildcard in the shape, the whole value escaped
        assertThat(s.parameterSets().get(0)).containsExactly("Mc\\_Davis%", "50\\%\\_off");
    }

    @Test
    void fixedAndNullSourcesFillEverySetWithoutSampling() throws SQLException {
        String sql = "select * from owners o where o.city = ? and o.id = ?";
        Snapshot db = new Snapshot();
        ParamShape nullShape = new ParamShape(2, "BIGINT", true, LengthBucket.NOT_APPLICABLE, false, false);

        SynthesizedStatement s = ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(text(1, false), nullShape), Map.of(1, "Madison")),
                new SynthesisConfig(2, 1, 3));

        verify(db.connection, never()).prepareStatement(anyString());
        assertThat(s.parameterSets()).hasSize(2).allSatisfy(set -> {
            assertThat(set[0]).isEqualTo("Madison");
            assertThat(set[1]).isEqualTo(new SqlNull(Types.BIGINT));
        });
    }

    @Test
    void anEmptyColumnIsRefused() throws SQLException {
        String sql = "select * from pets p where p.owner_id = ?";
        Snapshot db = new Snapshot().answer(sampleSql("\"pets\"", "\"owner_id\""));

        assertThatThrownBy(() -> ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(value(1))), THREE_SETS))
                .isInstanceOf(ReplayRefusedException.class)
                .hasMessageContaining("no non-null values of [\"owner_id\"] in \"pets\"");
    }

    @Test
    void aFailingSampleQueryIsRefusedWithTheCause() throws SQLException {
        String sql = "select * from pets p where p.owner_id = ?";
        Connection connection = mock(Connection.class);
        SQLException cause = new SQLException("relation \"pets\" does not exist", "42P01");
        when(connection.prepareStatement(anyString())).thenThrow(cause);

        assertThatThrownBy(() -> ParameterSynthesizer.synthesize(connection,
                new FocusedStatement(sql, List.of(value(1))), THREE_SETS))
                .isInstanceOf(ReplayRefusedException.class)
                .hasMessageContaining("cannot sample [\"owner_id\"] from \"pets\"")
                .hasMessageContaining("does not exist")
                .hasCause(cause);
    }

    @Test
    void betweenBoundsArePutInDatabaseOrder() throws SQLException {
        String sql = "select * from visits v where v.visit_date between ? and ?";
        String sample = sampleSql("\"visits\"", "\"visit_date\"");
        String order = "select min(\"visit_date\"), max(\"visit_date\") from \"visits\" where \"visit_date\" in (?, ?)";
        // occurrences 0 and 1 of one set: rows 0 and 1, sampled in md5 order (late date first)
        Snapshot db = new Snapshot().answer(sample, new Object[] {"2026-05-01"}, new Object[] {"2026-01-01"})
                .answer(order, new Object[] {"2026-01-01", "2026-05-01"});

        SynthesizedStatement s = ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(value(1), value(2))), new SynthesisConfig(1, 1, 3));

        PreparedStatement ps = db.statement(order);
        InOrder bound = inOrder(ps);
        bound.verify(ps).setObject(1, "2026-05-01");
        bound.verify(ps).setObject(2, "2026-01-01");
        assertThat(s.parameterSets().get(0)).containsExactly("2026-01-01", "2026-05-01");
    }

    @Test
    void bindSendsNullWithItsTypeAndOtherValuesAsObjects() throws SQLException {
        PreparedStatement ps = mock(PreparedStatement.class);
        ParameterSynthesizer.bind(ps, 1, new SqlNull(Types.DATE));
        ParameterSynthesizer.bind(ps, 2, 5L);
        verify(ps).setNull(1, Types.DATE);
        verify(ps).setObject(2, 5L);
    }

    /**
     * Defect E2E-2: {@code col = any (?)} gets {@code arrayElements} consecutive tuples of the sampling order per set,
     * typed by the column as pgjdbc names it; it is bound as a JDBC array created on the statement's connection.
     */
    @Test
    void anAnyArrayTakesArrayElementsRowsPerSetAndIsBoundAsAnArray() throws SQLException {
        String sql = "select * from visits v where v.pet_id = any (?) and v.description = ?";
        String sample = sampleSql("\"visits\"", "\"pet_id\"", "\"description\"");
        Object[][] rows = new Object[8][];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new Object[] {100 + i, "d" + i};
        }
        Snapshot db = new Snapshot().answer(sample, rows);
        java.sql.ResultSetMetaData meta = mock(java.sql.ResultSetMetaData.class);
        when(meta.getColumnTypeName(1)).thenReturn("serial");
        when(meta.getColumnTypeName(2)).thenReturn("VARCHAR");
        when(db.statement(sample).executeQuery().getMetaData()).thenReturn(meta);
        ParamShape array = new ParamShape(1, "ARRAY", false, LengthBucket.NOT_APPLICABLE, false, false);

        SynthesizedStatement s = ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(array, text(2, false))), new SynthesisConfig(2, 1, 3, 20, 0, 3));

        // 2 sets x (3 array elements); the equality takes the first tuple of each set's slice
        verify(db.statement(sample)).setInt(2, 6);
        assertThat(s.parameterSets()).containsExactly(
                new Object[] {new SqlArray("int4", new Object[] {100, 101, 102}), "d0"},
                new Object[] {new SqlArray("int4", new Object[] {103, 104, 105}), "d3"});

        PreparedStatement ps = mock(PreparedStatement.class);
        java.sql.Array jdbcArray = mock(java.sql.Array.class);
        when(ps.getConnection()).thenReturn(db.connection);
        when(db.connection.createArrayOf("int4", new Object[] {100, 101, 102})).thenReturn(jdbcArray);
        ParameterSynthesizer.bind(ps, 1, s.parameterSets().get(0)[0]);
        verify(ps).setArray(1, jdbcArray);
    }

    @Test
    void anArrayTypeTheDriverCannotBuildRefusesTheVerification() throws SQLException {
        String sql = "select * from pets p where p.kind = any (?)";
        String sample = sampleSql("\"pets\"", "\"kind\"");
        Snapshot db = new Snapshot().answer(sample, new Object[] {"cat"});
        java.sql.ResultSetMetaData meta = mock(java.sql.ResultSetMetaData.class);
        when(meta.getColumnTypeName(1)).thenReturn("pet_kind");
        when(db.statement(sample).executeQuery().getMetaData()).thenReturn(meta);
        when(db.connection.createArrayOf(org.mockito.ArgumentMatchers.eq("pet_kind"), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new SQLException("unknown type"));
        ParamShape array = new ParamShape(1, "ARRAY", false, LengthBucket.NOT_APPLICABLE, false, false);

        assertThatThrownBy(() -> ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(array)), new SynthesisConfig(1, 1, 3, 20, 0, 2)))
                .isInstanceOf(ReplayRefusedException.class).hasMessage("cannot bind an array of pet_kind: unknown type");
    }

    @Test
    void sqlArrayIsAValueWithAStableText() {
        SqlArray a = new SqlArray("int8", new Object[] {1L, 2L});
        Object[] elements = a.elements();
        elements[0] = 9L;
        assertThat(a).isEqualTo(new SqlArray("int8", new Object[] {1L, 2L})).hasSameHashCodeAs(
                new SqlArray("int8", new Object[] {1L, 2L})).hasToString("int8[][1, 2]");
        assertThat(a).isNotEqualTo(new SqlArray("int4", new Object[] {1L, 2L})).isNotEqualTo("int8[][1, 2]");
        assertThat(ParameterSynthesizer.arrayElementType("BIGSERIAL")).isEqualTo("int8");
        assertThat(ParameterSynthesizer.arrayElementType("smallserial")).isEqualTo("int2");
        assertThat(ParameterSynthesizer.arrayElementType("text")).isEqualTo("text");
    }

    @Test
    void sqlTypeFallsBackToOtherForANameThatIsNotAJdbcType() {
        assertThat(ParameterSynthesizer.sqlType("VARCHAR")).isEqualTo(Types.VARCHAR);
        assertThat(ParameterSynthesizer.sqlType("java.time.LocalDate")).isEqualTo(Types.OTHER);
    }

    @Test
    void emptyLengthBucketGivesTheMatchAllPrefixPattern() throws SQLException {
        String sql = "select * from owners o where o.last_name like ?";
        Snapshot db = new Snapshot().answer(sampleSql("\"owners\"", "\"last_name\""), new Object[] {"Davis"});
        ParamShape empty = new ParamShape(1, "VARCHAR", false, LengthBucket.EMPTY, false, true);

        SynthesizedStatement s = ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(empty)), new SynthesisConfig(1, 1, 3));

        assertThat(s.parameterSets().get(0)).containsExactly("%");
    }

    @Test
    void aBetweenWithAConstantUpperBoundNeedsNoOrdering() throws SQLException {
        String sql = "select * from visits v where v.visit_date between ? and '2026-12-31'";
        Snapshot db = new Snapshot().answer(sampleSql("\"visits\"", "\"visit_date\""), new Object[] {"2026-01-01"});

        SynthesizedStatement s = ParameterSynthesizer.synthesize(db.connection,
                new FocusedStatement(sql, List.of(value(1))), new SynthesisConfig(1, 1, 3));

        assertThat(s.parameterSets().get(0)).containsExactly("2026-01-01");
        verify(db.connection, org.mockito.Mockito.times(1)).prepareStatement(anyString());
    }
}
