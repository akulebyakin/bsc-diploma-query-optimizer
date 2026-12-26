package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import java.util.HashSet;
import java.util.Set;

/**
 * The connections that one request or run holds (ADR 0087). A use lasts while at least one connection is held; SQL on
 * any of them counts, so a transaction that waits for an inner one is not taken as idle. A connection that is not
 * given back on the thread of the request says nothing, and is left out.
 */
final class HeldConnections {

    /** Shorter uses are not sent: they are no evidence of a held connection and would only make batches larger. */
    static final long MIN_HELD_NANOS = 100_000_000L;

    private final Set<String> held = new HashSet<>(4);
    private long heldSince;
    private long databaseNanos;
    private long workedUntil;
    private long workedUntilMillis;
    private long idleNanos;
    private long idleSinceMillis;
    private ConnectionUse mostIdle;

    /** The connection {@code id} was handed out. */
    synchronized void opened(String id) {
        if (held.add(id) && held.size() == 1) {
            heldSince = System.nanoTime();
            workedUntil = heldSince;
            workedUntilMillis = System.currentTimeMillis();
            databaseNanos = 0;
            idleNanos = 0;
            idleSinceMillis = workedUntilMillis;
        }
    }

    /** The database has just worked for {@code nanos}. */
    synchronized void worked(long nanos) {
        if (held.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        idleUntil(now - nanos);
        databaseNanos += nanos;
        workedUntil = now;
        workedUntilMillis = System.currentTimeMillis();
    }

    /** The connection {@code id} was given back. */
    synchronized void closed(String id) {
        if (!held.remove(id) || !held.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        idleUntil(now);
        long heldNanos = now - heldSince;
        ConnectionUse use = new ConnectionUse(heldNanos, Math.min(heldNanos, databaseNanos), idleNanos,
                idleSinceMillis);
        if (heldNanos >= MIN_HELD_NANOS && (mostIdle == null || withoutSql(use) > withoutSql(mostIdle))) {
            mostIdle = use;
        }
    }

    /** The finished use with the most time without SQL; null if there is none worth sending. */
    synchronized ConnectionUse mostIdle() {
        return mostIdle;
    }

    private void idleUntil(long nanoTime) {
        if (nanoTime - workedUntil > idleNanos) {
            idleNanos = nanoTime - workedUntil;
            idleSinceMillis = workedUntilMillis;
        }
    }

    private static long withoutSql(ConnectionUse use) {
        return use.heldNanos() - use.databaseNanos();
    }
}
