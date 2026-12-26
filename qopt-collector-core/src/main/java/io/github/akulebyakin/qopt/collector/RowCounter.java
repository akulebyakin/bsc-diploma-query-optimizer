package io.github.akulebyakin.qopt.collector;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicLong;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;

/**
 * Counts the rows that the application reads from one {@link ResultSet} (ADR 0086). {@link CountedResultSet} tells it
 * about every move. In a job or an activity it also keeps a {@link RowSketch} of what was read, so that
 * the next run can tell whether it reads the same rows (ADR 0087); no value and no hash leaves the application (NFR4).
 *
 * <p>The application reads the rows after the statement has returned, so the event waits in the queue with its
 * counter, and the sender thread takes the total.
 */
final class RowCounter {

    private final AtomicLong rows = new AtomicLong();
    private volatile boolean finished;
    private volatile boolean scrolled;
    private final RowSketch sketch;
    private final boolean streamed;

    RowCounter(ResultSet resultSet) {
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

    /** True if a move can wait for the database; {@link #waited} wants to know how long. */
    boolean streamed() {
        return streamed;
    }

    /** The wait for more rows is time in the database, not time in which the connection does nothing. */
    void waited(long nanos) {
        RequestContext.Info run = RequestContext.current();
        if (run != null) {
            run.connections.worked(nanos);
        }
    }

    /** The application asked for the next row. */
    void moved(boolean more) {
        if (sketch != null) {
            sketch.endRow();
        }
        if (more) {
            rows.incrementAndGet();
        } else {
            finished = true;
        }
    }

    void closed() {
        if (sketch != null) {
            sketch.endRow();
        }
        finished = true;
    }

    /** The cursor was moved in another way, so the rows can no longer be counted. */
    void scrolled() {
        scrolled = true;
    }

    /** Notes a value that the application read, and returns it. */
    <T> T kept(T value) {
        if (sketch != null) {
            sketch.value(value);
        }
        return value;
    }

    boolean kept(boolean value) {
        if (sketch != null) {
            sketch.value(value);
        }
        return value;
    }

    byte kept(byte value) {
        if (sketch != null) {
            sketch.value(value);
        }
        return value;
    }

    short kept(short value) {
        if (sketch != null) {
            sketch.value(value);
        }
        return value;
    }

    int kept(int value) {
        if (sketch != null) {
            sketch.value(value);
        }
        return value;
    }

    long kept(long value) {
        if (sketch != null) {
            sketch.value(value);
        }
        return value;
    }

    float kept(float value) {
        if (sketch != null) {
            sketch.value(value);
        }
        return value;
    }

    double kept(double value) {
        if (sketch != null) {
            sketch.value(value);
        }
        return value;
    }
}
