package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.params.SynthesizedStatement;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 * PetClinic), or {@code IN (?, ..., ?)} with one parameter per id.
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

    private static final Pattern IN_LIST = Pattern.compile("(?i)\\bin\\s*\\(\\s*\\?\\s*\\)");
    private static final Pattern ANY_ARRAY = Pattern.compile("(?i)=\\s*any\\s*\\(\\s*\\?\\s*\\)");
    private static final Pattern EQ_PLACEHOLDER = Pattern.compile("\\s*=\\s*\\?");
    /** pgjdbc reports serial columns by their pseudo-type name, which {@code createArrayOf} does not accept. */
    private static final Map<String, String> ARRAY_ELEMENT_TYPES = Map.of(
            "serial", "int4", "bigserial", "int8", "smallserial", "int2");

    private final SynthesizedStatement parent;
    private final String keyColumn;
    private final String childSql;
    private final String batchSqlTemplate;
    private final BatchForm form;
    private final Mode mode;

    /**
     * @param parent           parent statement with its synthesized parameter sets
     * @param keyColumn        label of the parent result column that holds the child id
     * @param childSql         child statement with exactly one placeholder (the id)
     * @param batchSqlTemplate after-variant statement in the given form
     */
    public NPlusOneWorkload(SynthesizedStatement parent, String keyColumn, String childSql, String batchSqlTemplate,
                            BatchForm form, Mode mode) {
        validateTemplate(batchSqlTemplate, form);
        this.parent = parent;
        this.keyColumn = keyColumn;
        this.childSql = childSql;
        this.batchSqlTemplate = batchSqlTemplate;
        this.form = form;
        this.mode = mode;
    }

    @Override
    public WorkloadStats execute(Connection connection, RoundTripMeter meter) throws SQLException {
        int statements = 0;
        int children = 0;
        long rows = 0;
        MessageDigest digest = sha256();
        try (PreparedStatement parentPs = connection.prepareStatement(parent.sql());
             PreparedStatement childPs = mode == Mode.BEFORE ? connection.prepareStatement(childSql)
                     : form == BatchForm.ANY_ARRAY ? connection.prepareStatement(batchSqlTemplate) : null) {
            for (Object[] set : parent.parameterSets()) {
                FocusedWorkload.bindAll(parentPs, set);
                meter.beforeStatement();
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
                        meter.beforeStatement();
                        statements++;
                        children++;
                        try (ResultSet rs = childPs.executeQuery()) {
                            rows += FocusedWorkload.drain(rs);
                        }
                    }
                } else if (!keys.values().isEmpty()) {
                    if (form == BatchForm.ANY_ARRAY) {
                        childPs.setArray(1, array(connection, keys));
                        meter.beforeStatement();
                        statements++;
                        children++;
                        try (ResultSet rs = childPs.executeQuery()) {
                            rows += FocusedWorkload.drain(rs);
                        }
                    } else {
                        try (PreparedStatement batch = connection.prepareStatement(expandInList(batchSqlTemplate, keys.values().size()))) {
                            bindKeys(batch, keys);
                            meter.beforeStatement();
                            statements++;
                            children++;
                            try (ResultSet rs = batch.executeQuery()) {
                                rows += FocusedWorkload.drain(rs);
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
    }

    private Keys readKeys(PreparedStatement parentPs) throws SQLException {
        Set<Object> keys = new LinkedHashSet<>();
        long rows = 0;
        String type;
        try (ResultSet rs = parentPs.executeQuery()) {
            int keyIndex = rs.findColumn(keyColumn);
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
        String type = keys.sqlType().toLowerCase(Locale.ROOT);
        return connection.createArrayOf(ARRAY_ELEMENT_TYPES.getOrDefault(type, type), keys.values().toArray());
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
