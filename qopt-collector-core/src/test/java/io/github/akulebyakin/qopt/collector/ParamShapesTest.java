package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.sql.JDBCType;
import java.sql.PreparedStatement;
import java.sql.Types;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;
import org.junit.jupiter.api.Test;

class ParamShapesTest {

    private static ParameterSetOperation op(String setter, Object... args) {
        Method method = Arrays.stream(PreparedStatement.class.getMethods())
                .filter(m -> m.getName().equals(setter) && m.getParameterCount() == args.length)
                .findFirst().orElseThrow();
        return new ParameterSetOperation(method, args);
    }

    @Test
    void stringShapeHasBucketAndWildcards() {
        List<ParamShape> shapes = ParamShapes.of(List.of(
                op("setString", 1, "Dav%"),
                op("setString", 2, "%x%"),
                op("setString", 3, ""),
                op("setString", 4, "a".repeat(300))));
        assertThat(shapes).containsExactly(
                new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_8, false, true),
                new ParamShape(2, "VARCHAR", false, LengthBucket.UP_TO_8, true, true),
                new ParamShape(3, "VARCHAR", false, LengthBucket.EMPTY, false, false),
                new ParamShape(4, "VARCHAR", false, LengthBucket.LONGER, false, false));
    }

    @Test
    void numericAndTemporalTypesHaveNoLength() {
        List<ParamShape> shapes = ParamShapes.of(List.of(
                op("setInt", 1, 7),
                op("setLong", 2, 7L),
                op("setBigDecimal", 3, BigDecimal.ONE),
                op("setTimestamp", 4, new java.sql.Timestamp(0))));
        assertThat(shapes).extracting(ParamShape::jdbcType).containsExactly("INTEGER", "BIGINT", "NUMERIC", "TIMESTAMP");
        assertThat(shapes).allSatisfy(s -> assertThat(s.length()).isEqualTo(LengthBucket.NOT_APPLICABLE));
    }

    @Test
    void nullValues() {
        List<ParamShape> shapes = ParamShapes.of(List.of(
                op("setNull", 1, Types.VARCHAR),
                op("setString", 2, (Object) null),
                op("setNull", 3, Types.BIGINT)));
        assertThat(shapes).containsExactly(
                new ParamShape(1, "VARCHAR", true, LengthBucket.NOT_APPLICABLE, false, false),
                new ParamShape(2, "VARCHAR", true, LengthBucket.NOT_APPLICABLE, false, false),
                new ParamShape(3, "BIGINT", true, LengthBucket.NOT_APPLICABLE, false, false));
    }

    @Test
    void setObjectUsesTargetTypeOrJavaType() {
        UUID id = UUID.randomUUID();
        List<ParamShape> shapes = ParamShapes.of(List.of(
                op("setObject", 1, id),
                op("setObject", 2, "abc", Types.OTHER),
                op("setObject", 3, 5, JDBCType.SMALLINT),
                op("setObject", 4, "secret.person@example.org")));
        assertThat(shapes).extracting(ParamShape::jdbcType)
                .containsExactly("java.util.UUID", "OTHER", "SMALLINT", "java.lang.String");
        assertThat(shapes.get(3).length()).isEqualTo(LengthBucket.UP_TO_32);
    }

    @Test
    void bytesUseByteLength() {
        assertThat(ParamShapes.of(List.of(op("setBytes", 1, new byte[40]))))
                .containsExactly(new ParamShape(1, "VARBINARY", false, LengthBucket.UP_TO_255, false, false));
    }

    @Test
    void ordersByIndexAndLastCallWins() {
        List<ParamShape> shapes = ParamShapes.of(List.of(
                op("setLong", 2, 1L),
                op("setString", 1, "first"),
                op("setInt", 1, 3)));
        assertThat(shapes).extracting(ParamShape::index).containsExactly(1, 2);
        assertThat(shapes.get(0).jdbcType()).isEqualTo("INTEGER");
    }

    @Test
    void shapeNeverContainsTheValue() {
        String value = "secret.person@example.org";
        ParamShape shape = ParamShapes.of(List.of(op("setString", 1, value))).get(0);
        assertThat(shape.toString()).doesNotContain(value).doesNotContain("secret");
    }

    @Test
    void emptyInput() {
        assertThat(ParamShapes.of(List.of())).isEmpty();
        assertThat(ParamShapes.of(null)).isEmpty();
    }
}
