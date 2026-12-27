package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class CollectedPreparedStatementTest {

    private static final String SQL = "select * from owners where last_name like ? and id = ?";

    private final List<StatementEvent> events = new ArrayList<>();
    private Method called;
    private Object[] arguments;

    private interface Use {
        void with(PreparedStatement statement) throws SQLException;
    }

    private void use(String sql, Use use) throws Exception {
        try (Collector collector = Collector.withSink(TestConfigs.config(100, 50, Duration.ofSeconds(30)), json -> { }, events::add);
             Connection c = collector.wrap(StubJdbc.dataSource()).getConnection();
             PreparedStatement statement = c.prepareStatement(sql)) {
            assertThat(statement).isInstanceOf(CollectedPreparedStatement.class);
            assertThat(statement.getConnection()).isSameAs(c);
            use.with(statement);
        }
    }

    static Stream<Method> methods() {
        return Arrays.stream(PreparedStatement.class.getMethods())
                .filter(m -> !Modifier.isStatic(m.getModifiers()) && !m.getName().equals("getConnection"));
    }

    /** All methods of the interface: a call must reach the same method of the driver with the same arguments. */
    @ParameterizedTest
    @MethodSource("methods")
    void passesEveryCallOn(Method method) throws Exception {
        Object answer = method.getReturnType() == boolean.class ? Boolean.TRUE : zero(method.getReturnType());
        PreparedStatement driver = (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {PreparedStatement.class}, (proxy, m, args) -> {
                    called = m;
                    arguments = args;
                    return m.getName().equals(method.getName()) ? answer : zero(m.getReturnType());
                });
        Object[] args = Arrays.stream(method.getParameterTypes()).map(CollectedPreparedStatementTest::sample)
                .toArray();
        StatementListener listener = new StatementListener(new CodeLocator(List.of("none")), 1, (event, rows) -> { });
        PreparedStatement statement = new CollectedPreparedStatement(driver, SQL, "1", null,
                ProxyConfig.Builder.create().build(), listener);

        Object result = method.invoke(statement, args);

        assertThat(called.getName()).isEqualTo(method.getName());
        assertThat(called.getParameterTypes()).isEqualTo(method.getParameterTypes());
        assertThat(arguments == null ? new Object[0] : arguments).containsExactly(args);
        assertThat(result).isEqualTo(answer);
    }

    @Test
    void reportsShapesAndKeepsParametersForTheNextExecution() throws Exception {
        use(SQL, statement -> {
            statement.setString(1, "%abc");
            statement.setInt(2, 7);
            statement.executeQuery();
            statement.setNull(2, Types.BIGINT);
            statement.executeQuery();
            statement.clearParameters();
            statement.executeQuery();
        });

        ParamShape text = new ParamShape(1, "VARCHAR", false, LengthBucket.of(4), true, false);
        assertThat(events).extracting(StatementEvent::params).containsExactly(
                List.of(text, new ParamShape(2, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false)),
                List.of(text, new ParamShape(2, "BIGINT", true, LengthBucket.NOT_APPLICABLE, false, false)),
                List.of());
        assertThat(events).allMatch(StatementEvent::success).extracting(StatementEvent::sql).containsOnly(SQL);
    }

    @Test
    void reportsABatchOnceWithTheShapesOfItsFirstSet() throws Exception {
        use("insert into t values (?)", statement -> {
            statement.setString(1, "a%");
            statement.addBatch();
            statement.setNull(1, Types.VARCHAR);
            statement.addBatch();
            statement.executeBatch();
            statement.setObject(1, 5, Types.INTEGER);
            statement.addBatch();
            statement.clearBatch();
            statement.executeUpdate();
        });

        assertThat(events).extracting(StatementEvent::batchSize).containsExactly(2, 1);
        assertThat(events.get(0).params()).containsExactly(
                new ParamShape(1, "VARCHAR", false, LengthBucket.of(2), false, true));
        assertThat(events.get(1).params().get(0).jdbcType()).isEqualTo("INTEGER");
    }

    @Test
    void reportsAFailedExecutionAndLeavesAWrongIndexToTheDriver() throws Exception {
        use("select '" + "' from " + StubJdbc.FAILING_SQL_MARKER, statement -> {
            statement.setInt(0, 1);
            statement.setInt(Integer.MAX_VALUE, 1);
            assertThatThrownBy(statement::executeQuery).isInstanceOf(SQLException.class).hasMessage("stub failure");
        });

        assertThat(events).singleElement().matches(event -> !event.success() && event.params().isEmpty());
    }

    private static Object sample(Class<?> type) {
        if (type == String.class) {
            return "text";
        }
        return type == Class.class ? Integer.class : type == int.class ? Integer.valueOf(7) : zero(type);
    }

    private static Object zero(Class<?> type) {
        return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
    }
}
