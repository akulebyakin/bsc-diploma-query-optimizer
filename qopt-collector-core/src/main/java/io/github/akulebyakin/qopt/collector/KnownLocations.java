package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Remembers where a statement of an endpoint is called from, because walking the call stack is the most expensive part
 * of collecting a statement (ADR 0094). Nearly every statement of an endpoint comes from one place, if the statement
 * before it is known as well. So after {@value #LEARNED} walks with the same answer only one execution in
 * {@value #CHECK_ONE_IN}, chosen at random, walks the stack again: at most one per second, and after
 * {@value #SETTLED} such checks one in ten seconds. Once two places are seen, every execution walks the stack, as
 * without this class.
 *
 * <p>The error is bounded: until a second place is noticed, its executions of about one second, later ten (at least
 * {@value #CHECK_ONE_IN} on average) are reported with the first place, once per application start.
 */
final class KnownLocations {

    static final int LEARNED = 32;
    static final int CHECK_ONE_IN = 16;
    static final long CHECK_PAUSE_NANOS = 1_000_000_000L;
    /** After this many checks with the same answer {@link #LONG_PAUSE_NANOS} is the pause between two. */
    static final int SETTLED = 60;
    static final long LONG_PAUSE_NANOS = 10_000_000_000L;
    static final int MAX_ENTRIES = 5_000;
    /** Longer texts are not kept in memory for this. */
    static final int MAX_LENGTH = NormalizedSqlCache.MAX_LENGTH;

    private final ConcurrentMap<Key, Place> places = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    KnownLocations() {
        this(System::nanoTime);
    }

    KnownLocations(LongSupplier clock) {
        this.clock = clock;
    }

    /** A statement and its place; the previous one of a request tells apart two places with the same statement. */
    static final class Step {
        private final String sql;
        private final CodeLocation location;
        private final int hash;

        Step(String sql, CodeLocation location) {
            this.sql = sql;
            this.location = location;
            this.hash = Objects.hash(sql, location);
        }

        CodeLocation location() {
            return location;
        }

        @Override
        public boolean equals(Object other) {
            return this == other || other instanceof Step step && hash == step.hash && sql.equals(step.sql)
                    && Objects.equals(location, step.location);
        }

        /** Computed once, because it is asked for with every statement. */
        @Override
        public int hashCode() {
            return hash;
        }
    }

    /** No record: the generated {@code equals} of a record cost more here than the lookup itself. */
    private static final class Key {
        private final String endpoint;
        private final String sql;
        private final Step previous;
        private final int hash;

        Key(String endpoint, String sql, Step previous) {
            this.endpoint = endpoint;
            this.sql = sql;
            this.previous = previous;
            this.hash = 31 * (31 * sql.hashCode() + Objects.hashCode(endpoint)) + Objects.hashCode(previous);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && hash == key.hash && sql.equals(key.sql)
                    && Objects.equals(endpoint, key.endpoint) && Objects.equals(previous, key.previous);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    private static final class Place {
        private final Step step;
        private final AtomicInteger confirmed = new AtomicInteger(1);
        private volatile boolean several;
        private volatile long walkedAt;

        Place(Step step) {
            this.step = step;
        }

        long pause() {
            return confirmed.get() < LEARNED + SETTLED ? CHECK_PAUSE_NANOS : LONG_PAUSE_NANOS;
        }
    }

    /**
     * This execution with its place.
     *
     * @param endpoint endpoint or named run
     * @param sql      normalized text of the statement
     * @param previous the statement before it in the same request or run; null for the first one
     * @param walk     finds the place on the call stack; may return null
     */
    Step locate(String endpoint, String sql, Step previous, Supplier<CodeLocation> walk) {
        if (sql.length() > MAX_LENGTH) {
            return new Step("", walk.get());
        }
        Key key = new Key(endpoint, sql, previous);
        Place place = places.get(key);
        if (place != null && !place.several && place.confirmed.get() >= LEARNED
                && (ThreadLocalRandom.current().nextInt(CHECK_ONE_IN) != 0
                || clock.getAsLong() - place.walkedAt < place.pause())) {
            return place.step;
        }
        Step found = new Step(sql, walk.get());
        if (place == null) {
            if (places.size() < MAX_ENTRIES) {
                places.putIfAbsent(key, new Place(found));
            }
        } else if (!place.step.equals(found)) {
            place.several = true;
        } else {
            place.walkedAt = clock.getAsLong();
            if (place.confirmed.get() < LEARNED + SETTLED) {
                place.confirmed.incrementAndGet();
            }
        }
        return found;
    }

    int size() {
        return places.size();
    }
}
