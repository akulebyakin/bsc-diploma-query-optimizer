package io.github.akulebyakin.qopt.protocol;

/**
 * How long a request or run kept a database connection, and how little of that time was SQL (ADR 0087). Of several
 * uses in one request it is the one with the most time without SQL.
 *
 * @param heldNanos            time from getting the connection to giving it back
 * @param databaseNanos        time in SQL, commit and rollback meanwhile, part of {@code heldNanos}
 * @param idleNanos            longest time without SQL in a row, part of {@code heldNanos}
 * @param idleSinceEpochMillis when that time began, epoch milliseconds
 * @param idleInTransaction    whether a transaction was open during that time (ADR 0098); null from an older collector
 */
public record ConnectionUse(long heldNanos, long databaseNanos, long idleNanos, long idleSinceEpochMillis,
                            Boolean idleInTransaction) {

    public ConnectionUse {
        if (heldNanos < 0 || databaseNanos < 0 || idleNanos < 0) {
            throw new IllegalArgumentException("the times of a connection must not be negative");
        }
    }

    /** A use reported by a collector that does not know about transactions. */
    public ConnectionUse(long heldNanos, long databaseNanos, long idleNanos, long idleSinceEpochMillis) {
        this(heldNanos, databaseNanos, idleNanos, idleSinceEpochMillis, null);
    }
}
