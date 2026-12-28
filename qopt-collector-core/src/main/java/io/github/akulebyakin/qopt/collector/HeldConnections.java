package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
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
    /** Held connections without auto-commit: their next statement begins a transaction. */
    private final Set<String> manual = new HashSet<>(4);
    /** Held connections with an open transaction. */
    private final Set<String> open = new HashSet<>(4);
    /** Number of the open transaction of a connection, given to its first statement (ADR 0105). */
    private final Map<String, Integer> numbers = new HashMap<>(4);
    private int transactions;
    private long heldSince;
    private long databaseNanos;
    private long workedUntil;
    private long workedUntilMillis;
    private boolean waitsInTransaction;
    private long idleNanos;
    private long idleSinceMillis;
    private boolean idleInTransaction;
    private ConnectionUse mostIdle;

    /**
     * The connection {@code id} was handed out.
     *
     * @param manualCommit whether the pool has switched auto-commit off
     */
    synchronized void opened(String id, boolean manualCommit) {
        if (!held.add(id)) {
            return;
        }
        if (manualCommit) {
            manual.add(id);
        }
        if (held.size() == 1) {
            heldSince = System.nanoTime();
            waitFrom(heldSince);
            databaseNanos = 0;
            idleNanos = 0;
            idleSinceMillis = workedUntilMillis;
            idleInTransaction = false;
        }
    }

    /**
     * Auto-commit of the connection {@code id} was switched. Off begins a transaction and on ends it, so the wait
     * before the switch and the one after it are two.
     */
    synchronized void autoCommit(String id, boolean on) {
        if (!held.contains(id)) {
            return;
        }
        numbers.remove(id);
        if (on) {
            manual.remove(id);
            open.remove(id);
        } else if (manual.add(id)) {
            open.add(id);
        }
        if (waitsInTransaction == open.isEmpty()) {
            long now = System.nanoTime();
            idleUntil(now);
            waitFrom(now);
        }
    }

    /** The database has just worked for {@code nanos}. */
    synchronized void worked(long nanos) {
        if (!held.isEmpty()) {
            open.addAll(manual);
            work(nanos);
        }
    }

    /**
     * Number of the transaction that a statement on the connection {@code id} belongs to. Null with auto-commit: such
     * statements can still share one Hibernate session, so they are no evidence of separate units of work (DEF-83).
     * Null also for a connection that was taken before the request.
     */
    synchronized Integer transactionOf(String id) {
        if (!manual.contains(id)) {
            return null;
        }
        Integer number = numbers.get(id);
        if (number == null) {
            number = ++transactions;
            numbers.put(id, number);
        }
        return number;
    }

    /** The transaction of the connection {@code id} was committed or rolled back, which took {@code nanos}. */
    synchronized void ended(String id, long nanos) {
        if (!held.isEmpty()) {
            open.remove(id);
            numbers.remove(id);
            work(nanos);
        }
    }

    /** The connection {@code id} was given back. */
    synchronized void closed(String id) {
        manual.remove(id);
        open.remove(id);
        numbers.remove(id);
        if (!held.remove(id) || !held.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        idleUntil(now);
        long heldNanos = now - heldSince;
        ConnectionUse use = new ConnectionUse(heldNanos, Math.min(heldNanos, databaseNanos), idleNanos,
                idleSinceMillis, idleInTransaction);
        if (heldNanos >= MIN_HELD_NANOS && (mostIdle == null || withoutSql(use) > withoutSql(mostIdle))) {
            mostIdle = use;
        }
    }

    /** The finished use with the most time without SQL; null if there is none worth sending. */
    synchronized ConnectionUse mostIdle() {
        return mostIdle;
    }

    private void work(long nanos) {
        long now = System.nanoTime();
        idleUntil(now - nanos);
        databaseNanos += nanos;
        waitFrom(now);
    }

    private void waitFrom(long nanoTime) {
        workedUntil = nanoTime;
        workedUntilMillis = System.currentTimeMillis();
        waitsInTransaction = !open.isEmpty();
    }

    private void idleUntil(long nanoTime) {
        if (nanoTime - workedUntil > idleNanos) {
            idleNanos = nanoTime - workedUntil;
            idleSinceMillis = workedUntilMillis;
            idleInTransaction = waitsInTransaction;
        }
    }

    private static long withoutSql(ConnectionUse use) {
        return use.heldNanos() - use.databaseNanos();
    }
}
