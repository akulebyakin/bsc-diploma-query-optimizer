package io.github.akulebyakin.qopt.protocol;

import java.util.Objects;

/**
 * Shape of one bind parameter without its value (ADR 0004). The verifier uses it to synthesize values (ADR 0005).
 *
 * @param index            1-based JDBC parameter index
 * @param jdbcType         name of the {@link java.sql.JDBCType} or Java type used to bind, e.g. {@code VARCHAR}, {@code BIGINT}
 * @param isNull           true if the bound value was SQL NULL
 * @param length           length bucket for character and binary values; {@link LengthBucket#NOT_APPLICABLE} otherwise
 * @param leadingWildcard  true if a string value starts with {@code %} (LIKE pattern)
 * @param trailingWildcard true if a string value ends with {@code %} (LIKE pattern)
 */
public record ParamShape(
        int index,
        String jdbcType,
        boolean isNull,
        LengthBucket length,
        boolean leadingWildcard,
        boolean trailingWildcard) {

    public ParamShape {
        if (index < 1) {
            throw new IllegalArgumentException("index is 1-based");
        }
        Objects.requireNonNull(jdbcType, "jdbcType");
        Objects.requireNonNull(length, "length");
    }
}
