package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.stream.Stream;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class CountedResultSetTest {

    private Method called;
    private Object[] arguments;

    static Stream<Method> methods() {
        return Arrays.stream(ResultSet.class.getMethods()).filter(m -> !Modifier.isStatic(m.getModifiers()));
    }

    /** All methods of the interface: a call must reach the same method of the driver with the same arguments. */
    @ParameterizedTest
    @MethodSource("methods")
    void passesEveryCallOn(Method method) throws Exception {
        Object answer = method.getReturnType() == boolean.class ? Boolean.TRUE : zero(method.getReturnType());
        ResultSet driver = (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {ResultSet.class}, (proxy, m, args) -> {
                    called = m;
                    arguments = args;
                    return m.equals(method) ? answer : zero(m.getReturnType());
                });
        Object[] args = Arrays.stream(method.getParameterTypes()).map(CountedResultSetTest::sample).toArray();
        ResultSet counted = new CountedResultSet(driver, ProxyConfig.Builder.create().build());

        Object result = method.invoke(counted, args);

        assertThat(called).isEqualTo(method);
        assertThat(arguments == null ? new Object[0] : arguments).containsExactly(args);
        assertThat(result).isEqualTo(answer);
    }

    private static Object sample(Class<?> type) {
        if (type == String.class) {
            return "column";
        }
        return type == Class.class ? Integer.class : type == int.class ? Integer.valueOf(7) : zero(type);
    }

    private static Object zero(Class<?> type) {
        return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
    }
}
