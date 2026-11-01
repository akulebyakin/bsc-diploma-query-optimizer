package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.measure.RoundTripMeter;
import io.github.akulebyakin.qopt.replay.params.ParameterSynthesizer;
import io.github.akulebyakin.qopt.replay.params.SynthesizedStatement;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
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
 * {@code IN (...)} statement with exactly the same ids, or none when the parent returned no rows.
 */
public final class NPlusOneWorkload implements Workload {

    public enum Mode { BEFORE, AFTER }

    private final SynthesizedStatement parent;
    private final String keyColumn;
    private final String childSql;
    private final String batchSqlTemplate;
    private final Mode mode;

    /**
     * @param parent           parent statement with its synthesized parameter sets
     * @param keyColumn        label of the parent result column that holds the child id
     * @param childSql         child statement with exactly one placeholder (the id)
     * @param batchSqlTemplate after-variant statement containing {@code IN (?)}, expanded to one placeholder per id
     */
    public NPlusOneWorkload(SynthesizedStatement parent, String keyColumn, String childSql, String batchSqlTemplate, Mode mode) {
        this.parent = parent;
        this.keyColumn = keyColumn;
        this.childSql = childSql;
        this.batchSqlTemplate = batchSqlTemplate;
        this.mode = mode;
    }

    @Override
    public WorkloadStats execute(Connection connection, RoundTripMeter meter) throws SQLException {
        int statements = 0;
        int children = 0;
        long rows = 0;
        MessageDigest digest = sha256();
        try (PreparedStatement parentPs = connection.prepareStatement(parent.sql());
             PreparedStatement childPs = mode == Mode.BEFORE ? connection.prepareStatement(childSql) : null) {
            for (Object[] set : parent.parameterSets()) {
                for (int i = 0; i < set.length; i++) {
                    ParameterSynthesizer.bind(parentPs, i + 1, set[i]);
                }
                Set<Object> keys = new LinkedHashSet<>();
                meter.beforeStatement();
                statements++;
                try (ResultSet rs = parentPs.executeQuery()) {
                    int columns = rs.getMetaData().getColumnCount();
                    while (rs.next()) {
                        for (int c = 1; c <= columns; c++) {
                            rs.getObject(c);
                        }
                        Object key = rs.getObject(keyColumn);
                        if (key != null) {
                            keys.add(key);
                        }
                        rows++;
                    }
                }
                for (Object key : keys) {
                    digest.update(String.valueOf(key).getBytes(StandardCharsets.UTF_8));
                    digest.update((byte) 0);
                }
                digest.update((byte) 1);
                if (mode == Mode.BEFORE) {
                    for (Object key : keys) {
                        childPs.setObject(1, key);
                        meter.beforeStatement();
                        statements++;
                        children++;
                        try (ResultSet rs = childPs.executeQuery()) {
                            rows += FocusedWorkload.drain(rs);
                        }
                    }
                } else if (!keys.isEmpty()) {
                    try (PreparedStatement batch = connection.prepareStatement(expandInList(batchSqlTemplate, keys.size()))) {
                        int i = 1;
                        for (Object key : keys) {
                            batch.setObject(i++, key);
                        }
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
        return new WorkloadStats(statements, children, rows, HexFormat.of().formatHex(digest.digest()));
    }

    /**
     * Replaces the single {@code IN (?)} of the template (case and spacing free) by {@code IN (?, ..., ?)}.
     *
     * @throws IllegalArgumentException if the template has no or several {@code IN (?)} or other placeholders
     */
    public static String expandInList(String template, int size) {
        if (size < 1) {
            throw new IllegalArgumentException("size must be positive");
        }
        Matcher m = IN_LIST.matcher(template);
        if (!m.find()) {
            throw new IllegalArgumentException("after-variant SQL must contain 'IN (?)': " + template);
        }
        int start = m.start();
        int end = m.end();
        if (m.find()) {
            throw new IllegalArgumentException("after-variant SQL must contain exactly one 'IN (?)'");
        }
        String rest = template.substring(0, start) + template.substring(end);
        if (rest.indexOf('?') >= 0) {
            throw new IllegalArgumentException("after-variant SQL must have no placeholder besides 'IN (?)'");
        }
        List<String> marks = new ArrayList<>(Collections.nCopies(size, "?"));
        return template.substring(0, start) + "in (" + String.join(", ", marks) + ")" + template.substring(end);
    }

    /**
     * Derives the batch template from a child statement {@code ... col = ?}: the single {@code = ?} becomes
     * {@code in (?)}. This is the SQL a batch fetch emits ({@code @BatchSize}); it is an SQL-level equivalent of the fix.
     */
    public static String batchTemplateOf(String childSql) {
        Matcher m = EQ_PLACEHOLDER.matcher(childSql);
        if (!m.find() || m.find() || childSql.chars().filter(c -> c == '?').count() != 1) {
            throw new IllegalArgumentException("child SQL must contain exactly one '= ?' and no other placeholder");
        }
        return EQ_PLACEHOLDER.matcher(childSql).replaceFirst(" in (?)");
    }

    private static final Pattern IN_LIST =
            Pattern.compile("(?i)\\bin\\s*\\(\\s*\\?\\s*\\)");
    private static final Pattern EQ_PLACEHOLDER = Pattern.compile("\\s*=\\s*\\?");

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
