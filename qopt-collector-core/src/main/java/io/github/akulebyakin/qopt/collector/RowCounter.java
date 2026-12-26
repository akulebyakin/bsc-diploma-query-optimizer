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
 * Counts the rows that the application reads from one {@link ResultSet} (ADR 0086). It passes every call on, and only
 * looks at the answer of {@code next()}. In a job or an activity it also keeps a {@link RowSketch} of what was read, so that
 * the next run can tell whether it reads the same rows (ADR 0087); no value and no hash leaves the application (NFR4).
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
    private final RowSketch sketch;
    private final boolean streamed;

    RowCounter(ResultSet resultSet, ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
        this.resultSet = resultSet;
        this.proxyConfig = proxyConfig;
        RequestContext.Info run = RequestContext.current();
        this.sketch = run != null && run.sampled && RepeatedRows.compares(run.method) ? new RowSketch() : null;
        this.streamed = run != null && run.sampled && streamed(resultSet);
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

    /** What was read; null if it is not kept or cannot be compared. Only for a finished result. */
    RowSketch sketch() {
        return sketch;
    }

    /** With a fetch size, {@code next()} goes back to the database for more rows. */
    private static boolean streamed(ResultSet resultSet) {
        try {
            return resultSet.getFetchSize() > 0;
        } catch (SQLException e) {
            return false;
        }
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
                Object more = streamed ? timed(method, args) : call(method, args);
                if (sketch != null) {
                    sketch.endRow();
                }
                if (Boolean.TRUE.equals(more)) {
                    rows.incrementAndGet();
                } else {
                    finished = true;
                }
                return more;
            }
            case "close" -> {
                if (sketch != null) {
                    sketch.endRow();
                }
                finished = true;
            }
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
                if (sketch != null && args != null && method.getName().startsWith("get")) {
                    Object value = call(method, args);
                    sketch.value(value);
                    return value;
                }
            }
        }
        return isCommonMethod(method.getName())
                ? handleCommonMethod(method.getName(), resultSet, proxyConfig, args) : call(method, args);
    }

    /** The wait for more rows is time in the database, not time in which the connection does nothing. */
    private Object timed(Method method, Object[] args) throws Throwable {
        long start = System.nanoTime();
        try {
            return call(method, args);
        } finally {
            RequestContext.Info run = RequestContext.current();
            if (run != null) {
                run.connections.worked(System.nanoTime() - start);
            }
        }
    }

    private Object call(Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(resultSet, args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }
}
