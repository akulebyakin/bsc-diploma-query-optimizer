package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.measure.ReplayedQuery;
import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.params.ParameterSynthesizer;
import io.github.akulebyakin.qopt.replay.params.SynthesizedStatement;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * N+1 replay (ADR 0005). For every synthesized parameter set the parent statement runs first and the child ids are read
 * from its result in the same run, as the ORM does. Duplicate ids are removed (the ORM loads each parent entity once),
 * keeping the order of first appearance. {@link Mode#BEFORE} sends one child statement per id; {@link Mode#AFTER} one
 * batch statement with exactly the same ids, or none when the parent returned no rows.
 *
 * <p>The batch statement has one of two forms ({@link BatchForm}): {@code = any (?)} with one array parameter, which
 * is what Hibernate 6.6 emits for {@code @BatchSize} on PostgreSQL (ADR 0005 amendment, captured on the pinned
 * PetClinic), or {@code IN (?, ..., ?)} with one parameter per id. With a batch size, the ids of one parent execution
 * are sent in consecutive batches of at most that many ids, as {@code @BatchSize(size = n)} limits a batch; without
 * one, all of them in one statement.
 *
 * <p>The child id is read from one column of the parent result ({@link KeyColumn}): by label, or by the table and
 * column it comes from, which is needed when several columns share a label (PetClinic's pets statement returns
 * {@code p1_0.id} and {@code t1_0.id}).
 */
public final class NPlusOneWorkload implements Workload {

    public enum Mode { BEFORE, AFTER }

    /** Form of the after-variant statement. */
    public enum BatchForm {
        /** Template contains {@code = any (?)}; the ids are bound as one SQL array. */
        ANY_ARRAY,
        /** Template contains {@code in (?)}; expanded to one placeholder per id. */
        IN_LIST
    }

    /**
     * Column of the parent result that holds the child id.
     *
     * @param table  table the column comes from, or null to find the column by its label
     * @param column column name (with {@code table}) or label (without)
     */
    public record KeyColumn(String table, String column) {

        public KeyColumn {
            if (column == null || column.isBlank()) {
                throw new IllegalArgumentException("key column must not be blank");
            }
        }

        public static KeyColumn label(String label) {
            return new KeyColumn(null, label);
        }

        /** The first column of the result that comes from {@code table.column}; the label alone without a table. */
        int indexIn(ResultSet rs) throws SQLException {
            if (table == null) {
                return rs.findColumn(column);
            }
            ResultSetMetaData meta = rs.getMetaData();
            for (int c = 1; c <= meta.getColumnCount(); c++) {
                if (table.equalsIgnoreCase(meta.getTableName(c)) && column.equalsIgnoreCase(meta.getColumnName(c))) {
                    return c;
                }
            }
            throw new SQLException("the parent statement returns no column " + this);
        }

        @Override
        public String toString() {
            return table == null ? column : table + "." + column;
        }
    }

    private static final Pattern IN_LIST = Pattern.compile("(?i)\\bin\\s*\\(\\s*\\?\\s*\\)");
    private static final Pattern ANY_ARRAY = Pattern.compile("(?i)=\\s*any\\s*\\(\\s*\\?\\s*\\)");
    private static final Pattern EQ_PLACEHOLDER = Pattern.compile("\\s*=\\s*\\?");

    private final SynthesizedStatement parent;
    private final KeyColumn keyColumn;
    private final String childSql;
    private final String batchSqlTemplate;
    private final BatchForm form;
    private final int batchSize;
    private final Mode mode;

    /**
     * @param parent           parent statement with its synthesized parameter sets
     * @param keyColumn        label of the parent result column that holds the child id
     * @param childSql         child statement with exactly one placeholder (the id)
     * @param batchSqlTemplate after-variant statement in the given form
     */
    public NPlusOneWorkload(SynthesizedStatement parent, String keyColumn, String childSql, String batchSqlTemplate,
                            BatchForm form, Mode mode) {
        this(parent, KeyColumn.label(keyColumn), childSql, batchSqlTemplate, form, 0, mode);
    }

    /**
     * @param keyColumn the parent result column that holds the child id
     * @param batchSize largest number of ids in one batch statement; 0 for all ids of a parent execution in one
     */
    public NPlusOneWorkload(SynthesizedStatement parent, KeyColumn keyColumn, String childSql, String batchSqlTemplate,
                            BatchForm form, int batchSize, Mode mode) {
        validateTemplate(batchSqlTemplate, form);
        if (batchSize < 0) {
            throw new IllegalArgumentException("batch size must not be negative");
        }
        this.parent = parent;
        this.keyColumn = keyColumn;
        this.childSql = childSql;
        this.batchSqlTemplate = batchSqlTemplate;
        this.form = form;
        this.batchSize = batchSize;
        this.mode = mode;
    }

    @Override
    public WorkloadStats execute(Connection connection, RoundTripMeter meter) throws SQLException {
        int statements = 0;
        int children = 0;
        long rows = 0;
        MessageDigest digest = sha256();
        ReplayedQuery parentQuery = new ReplayedQuery("parent", parent.sql());
        ReplayedQuery childQuery = mode == Mode.BEFORE ? new ReplayedQuery("child", childSql)
                : new ReplayedQuery("batch", batchSqlTemplate);
        try (PreparedStatement parentPs = connection.prepareStatement(parent.sql());
             PreparedStatement childPs = mode == Mode.BEFORE ? connection.prepareStatement(childSql)
                     : form == BatchForm.ANY_ARRAY ? connection.prepareStatement(batchSqlTemplate) : null) {
            for (Object[] set : parent.parameterSets()) {
                FocusedWorkload.bindAll(parentPs, set);
                meter.beforeStatement(parentQuery);
                statements++;
                Keys keys = readKeys(parentPs);
                rows += keys.rows();
                for (Object key : keys.values()) {
                    digest.update(String.valueOf(key).getBytes(StandardCharsets.UTF_8));
                    digest.update((byte) 0);
                }
                digest.update((byte) 1);
                if (mode == Mode.BEFORE) {
                    for (Object key : keys.values()) {
                        childPs.setObject(1, key);
                        meter.beforeStatement(childQuery);
                        statements++;
                        children++;
                        try (ResultSet rs = childPs.executeQuery()) {
                            rows += FocusedWorkload.drain(rs);
                        }
                    }
                } else {
                    for (Keys batch : keys.batches(batchSize)) {
                        if (form == BatchForm.ANY_ARRAY) {
                            childPs.setArray(1, array(connection, batch));
                            meter.beforeStatement(childQuery);
                            statements++;
                            children++;
                            try (ResultSet rs = childPs.executeQuery()) {
                                rows += FocusedWorkload.drain(rs);
                            }
                        } else {
                            try (PreparedStatement in = connection.prepareStatement(
                                    expandInList(batchSqlTemplate, batch.values().size()))) {
                                bindKeys(in, batch);
                                meter.beforeStatement(childQuery);
                                statements++;
                                children++;
                                try (ResultSet rs = in.executeQuery()) {
                                    rows += FocusedWorkload.drain(rs);
                                }
                            }
                        }
                    }
                }
            }
        }
        return new WorkloadStats(statements, children, rows, HexFormat.of().formatHex(digest.digest()));
    }

    @Override
    public List<Plan> explain(Connection connection) throws SQLException {
        Object[] first = parent.parameterSets().get(0);
        List<Plan> plans = new ArrayList<>();
        plans.add(new Plan("parent", parent.sql(), FocusedWorkload.explain(connection, parent.sql(), first)));
        Keys keys;
        try (PreparedStatement ps = connection.prepareStatement(parent.sql())) {
            FocusedWorkload.bindAll(ps, first);
            keys = readKeys(ps);
        }
        if (keys.values().isEmpty()) {
            return plans;
        }
        keys = keys.batches(batchSize).get(0);
        if (mode == Mode.BEFORE) {
            plans.add(new Plan("child", childSql,
                    FocusedWorkload.explain(connection, childSql, new Object[] {keys.values().get(0)})));
        } else if (form == BatchForm.ANY_ARRAY) {
            plans.add(new Plan("batch", batchSqlTemplate,
                    FocusedWorkload.explain(connection, batchSqlTemplate, new Object[] {array(connection, keys)})));
        } else {
            String sql = expandInList(batchSqlTemplate, keys.values().size());
            plans.add(new Plan("batch", sql, FocusedWorkload.explain(connection, sql, keys.values().toArray())));
        }
        return plans;
    }

    private record Keys(List<Object> values, long rows, String sqlType) {

        /** Consecutive groups of at most {@code size} ids (all in one for 0); none when there are no ids. */
        List<Keys> batches(int size) {
            List<Keys> batches = new ArrayList<>();
            int step = size == 0 ? Math.max(1, values.size()) : size;
            for (int from = 0; from < values.size(); from += step) {
                batches.add(new Keys(values.subList(from, Math.min(values.size(), from + step)), rows, sqlType));
            }
            return batches;
        }
    }

    private Keys readKeys(PreparedStatement parentPs) throws SQLException {
        Set<Object> keys = new LinkedHashSet<>();
        long rows = 0;
        String type;
        try (ResultSet rs = parentPs.executeQuery()) {
            int keyIndex = keyColumn.indexIn(rs);
            type = rs.getMetaData().getColumnTypeName(keyIndex);
            int columns = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                for (int c = 1; c <= columns; c++) {
                    rs.getObject(c);
                }
                Object key = rs.getObject(keyIndex);
                if (key != null) {
                    keys.add(key);
                }
                rows++;
            }
        }
        return new Keys(new ArrayList<>(keys), rows, type);
    }

    private static Array array(Connection connection, Keys keys) throws SQLException {
        return connection.createArrayOf(ParameterSynthesizer.arrayElementType(keys.sqlType()), keys.values().toArray());
    }

    private static void bindKeys(PreparedStatement ps, Keys keys) throws SQLException {
        int i = 1;
        for (Object key : keys.values()) {
            ps.setObject(i++, key);
        }
    }

    /** Checks that the template has exactly one batch placeholder of the given form and no other placeholder. */
    public static void validateTemplate(String template, BatchForm form) {
        Matcher m = (form == BatchForm.ANY_ARRAY ? ANY_ARRAY : IN_LIST).matcher(template);
        String expected = form == BatchForm.ANY_ARRAY ? "'= any (?)'" : "'IN (?)'";
        if (!m.find()) {
            throw new IllegalArgumentException("after-variant SQL must contain " + expected + ": " + template);
        }
        int start = m.start();
        int end = m.end();
        if (m.find()) {
            throw new IllegalArgumentException("after-variant SQL must contain exactly one " + expected);
        }
        if ((template.substring(0, start) + template.substring(end)).indexOf('?') >= 0) {
            throw new IllegalArgumentException("after-variant SQL must have no placeholder besides " + expected);
        }
    }

    /** Replaces the single {@code IN (?)} of the template (case and spacing free) by {@code IN (?, ..., ?)}. */
    public static String expandInList(String template, int size) {
        if (size < 1) {
            throw new IllegalArgumentException("size must be positive");
        }
        validateTemplate(template, BatchForm.IN_LIST);
        Matcher m = IN_LIST.matcher(template);
        m.find();
        List<String> marks = new ArrayList<>(Collections.nCopies(size, "?"));
        return template.substring(0, m.start()) + "in (" + String.join(", ", marks) + ")" + template.substring(m.end());
    }

    /**
     * Derives the batch template from a child statement {@code ... col = ?} (exactly {@code =}, not {@code >=},
     * {@code <=} or {@code !=}): {@code = any (?)} for {@link BatchForm#ANY_ARRAY}, {@code in (?)} for
     * {@link BatchForm#IN_LIST}. It is an SQL-level equivalent of a batch fetch ({@code @BatchSize}).
     */
    public static String batchTemplateOf(String childSql, BatchForm form) {
        Matcher m = EQ_PLACEHOLDER.matcher(childSql);
        if (!m.find() || m.find() || childSql.chars().filter(c -> c == '?').count() != 1) {
            throw new IllegalArgumentException("child SQL must contain exactly one '= ?' and no other placeholder");
        }
        m = EQ_PLACEHOLDER.matcher(childSql);
        m.find();
        if (m.start() > 0 && "<>!".indexOf(childSql.charAt(m.start() - 1)) >= 0) {
            throw new IllegalArgumentException("child SQL must compare the id with '=', not '"
                    + childSql.charAt(m.start() - 1) + "='");
        }
        String replacement = form == BatchForm.ANY_ARRAY ? " = any (?)" : " in (?)";
        return childSql.substring(0, m.start()) + replacement + childSql.substring(m.end());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
