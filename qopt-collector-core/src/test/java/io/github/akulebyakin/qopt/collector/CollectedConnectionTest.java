package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class CollectedConnectionTest {

    private Method called;
    private Object[] arguments;

    @AfterEach
    void endRequest() {
        RequestContext.end();
    }

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(CollectedConnectionTest.class.getClassLoader(), new Class<?>[] {type},
                handler));
    }

    private static Connection collected(Connection driver) {
        return new CollectedConnection(driver, "1", LightProxyFactory.configure(ProxyConfig.Builder.create().build()),
                new StatementListener(new CodeLocator(List.of("none")), 1, (event, rows) -> { }));
    }

    static Stream<Method> methods() {
        return Arrays.stream(Connection.class.getMethods()).filter(m -> !Modifier.isStatic(m.getModifiers()));
    }

    /** All methods of the interface: a call must reach the same method of the driver with the same arguments. */
    @ParameterizedTest
    @MethodSource("methods")
    void passesEveryCallOn(Method method) throws Exception {
        boolean statement = Statement.class.isAssignableFrom(method.getReturnType());
        Object answer = method.getReturnType() == boolean.class ? Boolean.TRUE
                : statement ? stub(method.getReturnType(), (p, m, a) -> zero(m.getReturnType()))
                : zero(method.getReturnType());
        Connection driver = stub(Connection.class, (proxy, m, args) -> {
            called = m;
            arguments = args;
            return m.getName().equals(method.getName()) ? answer : zero(m.getReturnType());
        });
        Object[] args = Arrays.stream(method.getParameterTypes()).map(CollectedConnectionTest::sample).toArray();
        Connection connection = collected(driver);

        Object result = method.invoke(connection, args);

        assertThat(called.getName()).isEqualTo(method.getName());
        assertThat(called.getParameterTypes()).isEqualTo(method.getParameterTypes());
        assertThat(arguments == null ? new Object[0] : arguments).containsExactly(args);
        if (statement) {
            assertThat(((ProxyJdbcObject) result).getTarget()).isSameAs(answer);
            assertThat(((Statement) result).getConnection()).isSameAs(connection);
        } else {
            assertThat(result).isEqualTo(answer);
        }
    }

    @Test
    void wrapsEveryKindOfStatement() throws Exception {
        try (Connection connection = collected(StubJdbc.dataSource().getConnection());
             PreparedStatement prepared = connection.prepareStatement("select 1");
             Statement plain = connection.createStatement()) {
            assertThat(prepared).isInstanceOf(CollectedPreparedStatement.class);
            assertThat(plain).isInstanceOf(ProxyJdbcObject.class).isNotInstanceOf(CallableStatement.class);
        }
    }

    @Test
    void countsAConnectionAsGivenBackWhenClosingFails() throws Exception {
        RequestContext.begin("GET", true);
        RequestContext.setRoutePattern("/orders");
        Connection connection = collected(stub(Connection.class, (p, m, a) -> {
            throw new SQLException("broken");
        }));
        Thread.sleep(HeldConnections.MIN_HELD_NANOS / 1_000_000 + 5);

        assertThatThrownBy(connection::commit).isInstanceOf(SQLException.class).hasMessage("broken");
        assertThatThrownBy(connection::close).isInstanceOf(SQLException.class).hasMessage("broken");

        assertThat(RequestContext.finish().connection()).isNotNull();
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
