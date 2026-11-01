package io.github.akulebyakin.qopt.collector;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Counts and logs failures inside the collector (NFR6). Messages contain exception class names and counts only,
 * never SQL parameters or exception messages, which may quote values.
 */
final class CollectorDiagnostics {

    private static final Logger LOG = System.getLogger("io.github.akulebyakin.qopt.collector");

    private static final AtomicLong INTERNAL_ERRORS = new AtomicLong();

    private CollectorDiagnostics() {
    }

    /** Records an unexpected exception in collector code; the first one is logged as a warning. */
    static void internalError(Throwable t) {
        long count = INTERNAL_ERRORS.incrementAndGet();
        Level level = count == 1 ? Level.WARNING : Level.DEBUG;
        if (LOG.isLoggable(level)) {
            LOG.log(level, "qopt collector internal error #" + count + " (" + t.getClass().getName()
                    + "); the application is not affected");
        }
    }

    static long internalErrors() {
        return INTERNAL_ERRORS.get();
    }

    static void warn(String message) {
        LOG.log(Level.WARNING, message);
    }

    static void debug(String message) {
        if (LOG.isLoggable(Level.DEBUG)) {
            LOG.log(Level.DEBUG, message);
        }
    }
}
