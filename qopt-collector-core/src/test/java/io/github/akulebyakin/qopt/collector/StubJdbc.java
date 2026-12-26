package io.github.akulebyakin.qopt.collector;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;

/**
 * Minimal in-memory JDBC objects built from JDK proxies, so that unit tests need neither Docker nor H2 (ADR 0008).
 * Every statement succeeds and returns an empty result, except SQL containing {@code fail_me}, which throws, and SQL
 * containing {@code three_rows}.
 */
final class StubJdbc {

    static final String FAILING_SQL_MARKER = "fail_me";
    static final String THREE_ROWS_MARKER = "three_rows";

    private StubJdbc() {
    }

    static DataSource dataSource() {
        return proxy(DataSource.class, (p, m, a) -> switch (m.getName()) {
            case "getConnection" -> connection();
            default -> defaultValue(p, m.getName(), m.getReturnType(), a);
        });
    }

    private static Connection connection() {
        return proxy(Connection.class, (p, m, a) -> switch (m.getName()) {
            case "prepareStatement", "prepareCall" -> statement(PreparedStatement.class, (String) a[0]);
            case "createStatement" -> statement(Statement.class, null);
            case "getAutoCommit" -> true;
            default -> defaultValue(p, m.getName(), m.getReturnType(), a);
        });
    }

    private static <T extends Statement> T statement(Class<T> type, String preparedSql) {
        return proxy(type, (p, m, a) -> {
            String sql = a != null && a.length > 0 && a[0] instanceof String s ? s : preparedSql;
            switch (m.getName()) {
                case "executeQuery", "executeUpdate", "execute", "executeLargeUpdate" -> {
                    if (sql != null && sql.contains(FAILING_SQL_MARKER)) {
                        throw new SQLException("stub failure");
                    }
                    if (m.getName().equals("executeQuery")) {
                        return resultSet(sql != null && sql.contains(THREE_ROWS_MARKER) ? 3 : 0);
                    }
                    return defaultValue(p, m.getName(), m.getReturnType(), a);
                }
                case "executeBatch" -> {
                    return new int[0];
                }
                default -> {
                    return defaultValue(p, m.getName(), m.getReturnType(), a);
                }
            }
        });
    }

    private static ResultSet resultSet(int rows) {
        AtomicInteger left = new AtomicInteger(rows);
        return proxy(ResultSet.class, (p, m, a) -> switch (m.getName()) {
            case "next" -> left.getAndDecrement() > 0;
            case "getString" -> throw new SQLException("no such column");
            default -> defaultValue(p, m.getName(), m.getReturnType(), a);
        });
    }

    private static Object defaultValue(Object proxy, String name, Class<?> type, Object[] args) {
        switch (name) {
            case "toString":
                return "stub";
            case "hashCode":
                return System.identityHashCode(proxy);
            case "equals":
                return proxy == args[0];
            default:
                break;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(StubJdbc.class.getClassLoader(), new Class<?>[] {type}, handler);
    }
}
