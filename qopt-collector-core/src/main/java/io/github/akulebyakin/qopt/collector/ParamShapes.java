package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import java.sql.JDBCType;
import java.sql.SQLType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;

/**
 * Builds {@link ParamShape}s from the parameter-set calls recorded by datasource-proxy (US1.4, NFR4).
 *
 * <p>The bound value is read only to compute the null flag, the length bucket and the leading/trailing {@code %}
 * flags. It is not copied into the result, so values never reach the queue, the logs or the platform.
 */
public final class ParamShapes {

    private static final Map<String, String> SETTER_TYPES = Map.ofEntries(
            Map.entry("setString", "VARCHAR"),
            Map.entry("setNString", "NVARCHAR"),
            Map.entry("setInt", "INTEGER"),
            Map.entry("setLong", "BIGINT"),
            Map.entry("setShort", "SMALLINT"),
            Map.entry("setByte", "TINYINT"),
            Map.entry("setBoolean", "BOOLEAN"),
            Map.entry("setDouble", "DOUBLE"),
            Map.entry("setFloat", "REAL"),
            Map.entry("setBigDecimal", "NUMERIC"),
            Map.entry("setDate", "DATE"),
            Map.entry("setTime", "TIME"),
            Map.entry("setTimestamp", "TIMESTAMP"),
            Map.entry("setBytes", "VARBINARY"),
            Map.entry("setBlob", "BLOB"),
            Map.entry("setClob", "CLOB"),
            Map.entry("setNClob", "NCLOB"),
            Map.entry("setArray", "ARRAY"),
            Map.entry("setURL", "DATALINK"),
            Map.entry("setRowId", "ROWID"),
            Map.entry("setSQLXML", "SQLXML"),
            Map.entry("setAsciiStream", "LONGVARCHAR"),
            Map.entry("setCharacterStream", "LONGVARCHAR"),
            Map.entry("setNCharacterStream", "LONGNVARCHAR"),
            Map.entry("setUnicodeStream", "LONGVARCHAR"),
            Map.entry("setBinaryStream", "LONGVARBINARY"),
            Map.entry("setRef", "REF"));

    private ParamShapes() {
    }

    /** Shapes for one parameter set, ordered by index. The last call for an index wins, as in JDBC. */
    public static List<ParamShape> of(List<ParameterSetOperation> operations) {
        if (operations == null || operations.isEmpty()) {
            return List.of();
        }
        TreeMap<Integer, ParamShape> byIndex = new TreeMap<>();
        int nextNamed = 1;
        for (ParameterSetOperation op : operations) {
            if (op == null || op.getMethod() == null || op.getArgs() == null || op.getArgs().length == 0
                    || ParameterSetOperation.isRegisterOutParameterOperation(op)) {
                continue;
            }
            Object key = op.getArgs()[0];
            int index;
            if (key instanceof Integer i && i >= 1) {
                index = i;
            } else {
                // named CallableStatement parameters: keep call order after the indexed ones
                while (byIndex.containsKey(nextNamed)) {
                    nextNamed++;
                }
                index = nextNamed;
            }
            Object[] args = op.getArgs();
            boolean setNull = "setNull".equals(op.getMethod().getName());
            byIndex.put(index, shape(index, op.getMethod().getName(), !setNull && args.length > 1 ? args[1] : null,
                    setNull ? args.length > 1 ? args[1] : null : args.length > 2 ? args[2] : null));
        }
        return new ArrayList<>(byIndex.values());
    }

    /**
     * Shape of one setter call.
     *
     * @param index  1-based parameter index
     * @param setter JDBC setter name, e.g. {@code setString}
     * @param value  the bound value; null for {@code setNull}
     * @param type   JDBC type of {@code setNull} and {@code setObject}; null if there is none
     */
    static ParamShape shape(int index, String setter, Object value, Object type) {
        if ("setNull".equals(setter)) {
            return new ParamShape(index, type != null ? typeName(type) : "NULL", true,
                    LengthBucket.NOT_APPLICABLE, false, false);
        }
        String jdbcType;
        if ("setObject".equals(setter)) {
            jdbcType = type != null ? typeName(type) : value == null ? "OTHER" : value.getClass().getName();
        } else {
            jdbcType = SETTER_TYPES.getOrDefault(setter, setter);
        }
        if (value == null) {
            return new ParamShape(index, jdbcType, true, LengthBucket.NOT_APPLICABLE, false, false);
        }
        if (value instanceof CharSequence text) {
            int length = text.length();
            return new ParamShape(index, jdbcType, false, LengthBucket.of(length),
                    length > 0 && text.charAt(0) == '%', length > 0 && text.charAt(length - 1) == '%');
        }
        if (value instanceof byte[] bytes) {
            return new ParamShape(index, jdbcType, false, LengthBucket.of(bytes.length), false, false);
        }
        return new ParamShape(index, jdbcType, false, LengthBucket.NOT_APPLICABLE, false, false);
    }

    private static String typeName(Object type) {
        if (type instanceof Integer code) {
            try {
                return JDBCType.valueOf(code).getName();
            } catch (IllegalArgumentException e) {
                return "VENDOR_" + code;
            }
        }
        if (type instanceof SQLType sqlType) {
            return sqlType.getName();
        }
        return "OTHER";
    }
}
