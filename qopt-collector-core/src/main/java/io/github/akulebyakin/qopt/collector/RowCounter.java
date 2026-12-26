package io.github.akulebyakin.qopt.collector;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicLong;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;
import net.ttddyy.dsproxy.proxy.ProxyLogicSupport;
import net.ttddyy.dsproxy.proxy.ResultSetProxyLogic;

/**
 * Counts the rows that the application reads from one {@link ResultSet} (ADR 0084). It passes every call on, and only
 * looks at the answer of {@code next()}, never at a value of a row (NFR4).
 *
 * <p>The application reads the rows after the statement has returned, so the event waits in the queue with its
 * counter, and the sender thread takes the total.
 */
final class RowCounter extends ProxyLogicSupport implements ResultSetProxyLogic {

    private final ResultSet resultSet;
    private final ProxyConfig proxyConfig;
    private final AtomicLong rows = new AtomicLong();
    private volatile boolean finished;
    private volatile boolean scrolled;

    RowCounter(ResultSet resultSet, ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
        this.resultSet = resultSet;
        this.proxyConfig = proxyConfig;
    }

    /** The counter behind {@code result}; null if it is not a counted result set. */
    static RowCounter of(Object result) {
        try {
            return result instanceof ProxyJdbcObject && result instanceof ResultSet counted
                    && counted.isWrapperFor(RowCounter.class) ? counted.unwrap(RowCounter.class) : null;
        } catch (SQLException e) {
            return null; // another proxy that knows no wrappers: the statement is reported without its rows
        }
    }

    /** Rows read; null while the application is still reading, or if it moved the cursor in another way. */
    Long total() {
        return finished && !scrolled ? rows.get() : null;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        return performProxyLogic(proxy, method, args, null);
    }

    @Override
    protected Object performProxyLogic(Object proxy, Method method, Object[] args, MethodExecutionContext context)
            throws Throwable {
        switch (method.getName()) {
            case "next" -> {
                Object more = call(method, args);
                if (Boolean.TRUE.equals(more)) {
                    rows.incrementAndGet();
                } else {
                    finished = true;
                }
                return more;
            }
            case "close" -> finished = true;
            case "absolute", "relative", "first", "last", "previous", "beforeFirst", "afterLast" -> scrolled = true;
            case "isWrapperFor" -> {
                if (args[0] == RowCounter.class) {
                    return true;
                }
            }
            case "unwrap" -> {
                if (args[0] == RowCounter.class) {
                    return this;
                }
            }
            default -> {
                // a getter, passed on below
            }
        }
        return isCommonMethod(method.getName())
                ? handleCommonMethod(method.getName(), resultSet, proxyConfig, args) : call(method, args);
    }

    private Object call(Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(resultSet, args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }
}
