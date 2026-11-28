package io.github.akulebyakin.qopt.replay.params;

import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.JDBCType;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Synthesizes parameter values from the snapshot (ADR 0005). Two steps: {@link #plan} decides for every parameter where
 * its value comes from and refuses what cannot be inferred (pure, no database); {@link #synthesize} samples the values.
 *
 * <p>Sampling is deterministic: for each table, distinct tuples of the needed columns are ordered by
 * {@code md5(tuple::text || ':' || seed)} and the first {@code parameterSets x occurrences} are taken. The order depends
 * only on the data and the seed, not on the physical row order or {@code setseed}. Columns of one table are sampled as
 * tuples, so values used together in one statement come from the same row. A {@code BETWEEN} pair is ordered by the
 * database ({@code min}, {@code max} under the column's type and collation). The array of {@code col = any (?)} takes
 * {@link SynthesisConfig#arrayElements} consecutive tuples of the same order. Pagination values have no column and are
 * fixed by {@link SynthesisConfig#rowLimit} and {@link SynthesisConfig#rowOffset}.
 */
public final class ParameterSynthesizer {

    private ParameterSynthesizer() {
    }

    /** Where one parameter's value comes from. */
    public sealed interface Source {
        record Fixed(Object value) implements Source {
        }

        record Null(int sqlType) implements Source {
        }

        /** @param likePrefix prefix length for a {@code prefix%} pattern, or -1 for a plain value (a LIKE value without wildcards is escaped) */
        record Sampled(ParameterBinding.Column binding, int likePrefix) implements Source {
        }
    }

    /** @param sources one per parameter, in index order */
    public record Plan(String sql, List<Source> sources, List<String> descriptions, List<String> notes) {
    }

    public static Plan plan(FocusedStatement statement, SynthesisConfig config) {
        InferredStatement inferred = ColumnInference.infer(statement.sql());
        List<ParamShape> shapes = new ArrayList<>(statement.shapes());
        shapes.sort(Comparator.comparingInt(ParamShape::index));
        for (int i = 0; i < shapes.size(); i++) {
            if (shapes.get(i).index() != i + 1) {
                throw new ReplayRefusedException("parameter shapes must have indexes 1.." + shapes.size());
            }
        }
        if (inferred.bindings().size() != shapes.size()) {
            throw new ReplayRefusedException("statement has " + inferred.bindings().size() + " placeholders but "
                    + shapes.size() + " parameter shapes; an inline literal masked by the collector cannot be restored");
        }
        List<Source> sources = new ArrayList<>();
        List<String> descriptions = new ArrayList<>();
        for (ParameterBinding binding : inferred.bindings()) {
            int index = binding.index();
            ParamShape shape = shapes.get(index - 1);
            if (statement.fixedValues().containsKey(index)) {
                sources.add(new Source.Fixed(statement.fixedValues().get(index)));
                descriptions.add("$" + index + ": fixed value supplied by the caller");
                continue;
            }
            // Java 17 (ADR 0020): no pattern matching in switch; the sealed interface leaves Column as the last case
            if (binding instanceof ParameterBinding.Unresolved u) {
                throw new ReplayRefusedException("parameter $" + index + " cannot be inferred: " + u.reason());
            } else if (binding instanceof ParameterBinding.Pagination p && shape.isNull()) {
                // LIMIT NULL means no limit: replay what was captured, not the configured row limit
                sources.add(new Source.Null(sqlType(shape.jdbcType())));
                descriptions.add(p + ": NULL as captured");
            } else if (binding instanceof ParameterBinding.Pagination p) {
                boolean offset = "OFFSET".equals(p.clause());
                int value = offset ? config.rowOffset() : config.rowLimit();
                sources.add(new Source.Fixed(value));
                descriptions.add(p + ": fixed " + value + " (" + (offset ? "rowOffset" : "rowLimit")
                        + " of the synthesis settings; the collector records no values)");
            } else {
                ParameterBinding.Column c = (ParameterBinding.Column) binding;
                if (shape.isNull()) {
                    sources.add(new Source.Null(sqlType(shape.jdbcType())));
                    descriptions.add(c + ": NULL as captured");
                } else if (c.operator() == ParameterBinding.Operator.ANY) {
                    sources.add(new Source.Sampled(c, -1));
                    descriptions.add(c + ": array of " + config.arrayElements() + " sampled values"
                            + " (arrayElements of the synthesis settings)");
                } else if (c.operator() == ParameterBinding.Operator.LIKE) {
                    if (shape.leadingWildcard()) {
                        throw new ReplayRefusedException("parameter $" + index
                                + " is a LIKE pattern with a leading wildcard; only prefix patterns are synthesized");
                    }
                    if (shape.trailingWildcard()) {
                        int prefix = LikePatterns.prefixLength(config.likePrefixLength(), shape.length());
                        sources.add(new Source.Sampled(c, prefix));
                        descriptions.add(c + ": escaped prefix of " + prefix + " characters of a sampled value + '%'");
                    } else {
                        sources.add(new Source.Sampled(c, -1));
                        descriptions.add(c + ": escaped sampled value (no wildcard in the shape)");
                    }
                } else {
                    sources.add(new Source.Sampled(c, -1));
                    descriptions.add(c + ": sampled value");
                }
            }
        }
        return new Plan(inferred.executableSql(), sources, descriptions, inferred.notes());
    }

    public static SynthesizedStatement synthesize(Connection connection, FocusedStatement statement, SynthesisConfig config)
            throws SQLException {
        Plan plan = plan(statement, config);
        int sets = config.parameterSets();
        int n = plan.sources().size();
        Object[][] values = new Object[sets][n];

        // group sampled parameters by table; one tuple sample per table
        Map<String, List<Integer>> byTable = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            Source source = plan.sources().get(i);
            if (source instanceof Source.Fixed f) {
                fill(values, i, f.value());
            } else if (source instanceof Source.Null nul) {
                fill(values, i, new SqlNull(nul.sqlType()));
            } else {
                Source.Sampled s = (Source.Sampled) source;
                byTable.computeIfAbsent(s.binding().column().quotedTable(), k -> new ArrayList<>()).add(i);
            }
        }
        List<String> notes = new ArrayList<>(plan.notes());
        for (List<Integer> params : byTable.values()) {
            sampleTable(connection, plan, params, config, values, notes);
        }
        orderBetweenPairs(connection, plan, values);
        List<Object[]> parameterSets = new ArrayList<>(List.of(values));
        return new SynthesizedStatement(plan.sql(), parameterSets, plan.descriptions(), notes, digest(values));
    }

    private static void sampleTable(Connection connection, Plan plan, List<Integer> params, SynthesisConfig config,
                                    Object[][] values, List<String> notes) throws SQLException {
        int sets = config.parameterSets();
        List<String> columns = new ArrayList<>();
        int occurrences = 1;
        boolean arrays = false;
        ColumnRef any = null;
        for (int i : params) {
            ParameterBinding.Column b = ((Source.Sampled) plan.sources().get(i)).binding();
            any = b.column();
            if (!columns.contains(b.column().quotedColumn())) {
                columns.add(b.column().quotedColumn());
            }
            boolean array = b.operator() == ParameterBinding.Operator.ANY;
            arrays |= array;
            occurrences = Math.max(occurrences, b.occurrence() + (array ? config.arrayElements() : 1));
        }
        String list = String.join(", ", columns);
        String notNull = String.join(" and ", columns.stream().map(c -> c + " is not null").toList());
        String sql = "select " + list + " from (select distinct " + list + " from " + any.quotedTable() + " where "
                + notNull + ") d order by md5(d::text || ?), d::text limit ?";
        int wanted = sets * occurrences;
        List<Object[]> rows = new ArrayList<>();
        List<String> types = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, ":" + config.seed());
            ps.setInt(2, wanted);
            try (ResultSet rs = ps.executeQuery()) {
                if (arrays) {
                    // element types for createArrayOf, as PostgreSQL names them (int4, varchar, ...)
                    for (int c = 1; c <= columns.size(); c++) {
                        types.add(arrayElementType(rs.getMetaData().getColumnTypeName(c)));
                    }
                }
                while (rs.next()) {
                    Object[] row = new Object[columns.size()];
                    for (int c = 0; c < row.length; c++) {
                        row[c] = rs.getObject(c + 1);
                    }
                    rows.add(row);
                }
            }
        } catch (SQLException e) {
            throw new ReplayRefusedException("cannot sample " + columns + " from " + any.quotedTable() + ": "
                    + e.getMessage(), e);
        }
        if (rows.isEmpty()) {
            throw new ReplayRefusedException("no non-null values of " + columns + " in " + any.quotedTable()
                    + " on the snapshot");
        }
        if (rows.size() < wanted) {
            notes.add(any.quotedTable() + " " + columns + ": only " + rows.size() + " distinct values for " + wanted
                    + " needed; values are reused cyclically");
        }
        for (int s = 0; s < sets; s++) {
            for (int i : params) {
                Source.Sampled src = (Source.Sampled) plan.sources().get(i);
                int column = columns.indexOf(src.binding().column().quotedColumn());
                int first = s * occurrences + src.binding().occurrence();
                if (src.binding().operator() == ParameterBinding.Operator.ANY) {
                    Object[] elements = new Object[config.arrayElements()];
                    for (int k = 0; k < elements.length; k++) {
                        elements[k] = rows.get((first + k) % rows.size())[column];
                    }
                    values[s][i] = array(connection, types.get(column), elements);
                    continue;
                }
                Object v = rows.get(first % rows.size())[column];
                if (src.binding().operator() == ParameterBinding.Operator.LIKE) {
                    String text = String.valueOf(v);
                    v = src.likePrefix() < 0 ? LikePatterns.escape(text) : LikePatterns.prefixPattern(text, src.likePrefix());
                }
                values[s][i] = v;
            }
        }
    }

    /** Puts the two bounds of every {@code BETWEEN} in database order, so the range is never empty by construction. */
    private static void orderBetweenPairs(Connection connection, Plan plan, Object[][] values) throws SQLException {
        for (int i = 0; i + 1 < plan.sources().size(); i++) {
            if (plan.sources().get(i) instanceof Source.Sampled lo
                    && lo.binding().operator() == ParameterBinding.Operator.BETWEEN && lo.binding().occurrence() == 0
                    && plan.sources().get(i + 1) instanceof Source.Sampled hi
                    && hi.binding().operator() == ParameterBinding.Operator.BETWEEN && hi.binding().occurrence() == 1) {
                ColumnRef col = lo.binding().column();
                String sql = "select min(" + col.quotedColumn() + "), max(" + col.quotedColumn() + ") from "
                        + col.quotedTable() + " where " + col.quotedColumn() + " in (?, ?)";
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    for (Object[] set : values) {
                        ps.setObject(1, set[i]);
                        ps.setObject(2, set[i + 1]);
                        try (ResultSet rs = ps.executeQuery()) {
                            rs.next();
                            set[i] = rs.getObject(1);
                            set[i + 1] = rs.getObject(2);
                        }
                    }
                }
            }
        }
    }

    /** Binds one synthesized value. */
    public static void bind(PreparedStatement ps, int index, Object value) throws SQLException {
        if (value instanceof SqlNull nul) {
            ps.setNull(index, nul.sqlType());
        } else if (value instanceof SqlArray array) {
            ps.setArray(index, ps.getConnection().createArrayOf(array.elementType(), array.elements()));
        } else {
            ps.setObject(index, value);
        }
    }

    /**
     * The array value; the driver must accept its element type now, so that a type it cannot build (an enum or domain
     * it does not resolve) refuses the verification here instead of failing the workload later.
     */
    private static SqlArray array(Connection connection, String elementType, Object[] elements) {
        try {
            connection.createArrayOf(elementType, elements);
        } catch (SQLException e) {
            throw new ReplayRefusedException("cannot bind an array of " + elementType + ": " + e.getMessage(), e);
        }
        return new SqlArray(elementType, elements);
    }

    /**
     * Element type for {@code Connection.createArrayOf} from a column type as pgjdbc reports it: lower case, and the
     * serial pseudo-types, which {@code createArrayOf} does not accept, as their integer types.
     */
    public static String arrayElementType(String columnType) {
        String type = columnType.toLowerCase(java.util.Locale.ROOT);
        return switch (type) {
            case "serial" -> "int4";
            case "bigserial" -> "int8";
            case "smallserial" -> "int2";
            default -> type;
        };
    }

    static int sqlType(String jdbcType) {
        try {
            return JDBCType.valueOf(jdbcType).getVendorTypeNumber();
        } catch (IllegalArgumentException e) {
            return Types.OTHER;
        }
    }

    private static void fill(Object[][] values, int i, Object v) {
        for (Object[] set : values) {
            set[i] = v;
        }
    }

    static String digest(Object[][] values) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Object[] set : values) {
                for (Object v : set) {
                    md.update(String.valueOf(v).getBytes(StandardCharsets.UTF_8));
                    md.update((byte) 0);
                }
                md.update((byte) 1);
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
