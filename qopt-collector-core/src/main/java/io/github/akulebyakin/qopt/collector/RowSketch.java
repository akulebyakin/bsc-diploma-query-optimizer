package io.github.akulebyakin.qopt.collector;

import java.util.Arrays;

/**
 * A fixed-size sample of a set of rows (ADR 0087): the {@value #SIZE} smallest hashes of its rows. Two runs that read
 * the same row keep or drop it alike, so two samples tell which share of the rows is the same, whatever their number.
 * The hash of a row comes from the values the application asked for; it stays in the memory of the application.
 */
final class RowSketch {

    static final int SIZE = 128;

    private long[] smallest = new long[16];
    private int size;
    private long row;
    private boolean read;
    private boolean comparable = true;

    /** A value of the current row was read. */
    void value(Object value) {
        if (!comparable) {
            return;
        }
        int hash;
        if (value == null) {
            hash = 0;
        } else if (value instanceof byte[] bytes) {
            hash = Arrays.hashCode(bytes);
        } else if (hasValueHash(value.getClass())) {
            hash = value.hashCode();
        } else {
            comparable = false; // a stream, an array or a large object: its content was not seen
            return;
        }
        row = mix(row * 31 + hash + 1);
        read = true;
    }

    /** The cursor leaves the current row. */
    void endRow() {
        if (read) {
            add(mix(row));
            row = 0;
            read = false;
        }
    }

    void addAll(RowSketch other) {
        comparable &= other.comparable;
        for (int i = 0; i < other.size; i++) {
            add(other.smallest[i]);
        }
    }

    /** False if a value of a type was read that cannot be compared, or if no value was read. */
    boolean comparable() {
        return comparable && size > 0;
    }

    /**
     * Share of these rows that {@code before} has as well, from 0 to 1. Only hashes up to the largest one that
     * {@code before} kept can be looked up in it.
     *
     * @return null if no row can be looked up
     */
    Double shareIn(RowSketch before) {
        long limit = before.size == SIZE ? before.smallest[SIZE - 1] : Long.MAX_VALUE;
        int known = 0;
        int same = 0;
        for (int i = 0; i < size && smallest[i] <= limit; i++) {
            known++;
            if (Arrays.binarySearch(before.smallest, 0, before.size, smallest[i]) >= 0) {
                same++;
            }
        }
        return known == 0 ? null : (double) same / known;
    }

    private void add(long hash) {
        if (size == SIZE && hash >= smallest[SIZE - 1]) {
            return;
        }
        int found = Arrays.binarySearch(smallest, 0, size, hash);
        if (found >= 0) {
            return;
        }
        int at = -found - 1;
        if (size == smallest.length && size < SIZE) {
            smallest = Arrays.copyOf(smallest, size * 2);
        }
        int moved = Math.min(size, SIZE - 1) - at;
        System.arraycopy(smallest, at, smallest, at + 1, moved);
        smallest[at] = hash;
        size = Math.min(size + 1, SIZE);
    }

    /** Types whose {@code hashCode} is computed from the value: the same in every run. */
    private static boolean hasValueHash(Class<?> type) {
        String name = type.getName();
        return name.startsWith("java.lang.") || name.startsWith("java.math.") || name.startsWith("java.time.")
                || type == java.util.UUID.class || java.util.Date.class.isAssignableFrom(type)
                || "org.postgresql.util.PGobject".equals(name);
    }

    /** Spreads the bits (finalizer of MurmurHash3), so that the smallest hashes are a random sample of the rows. */
    private static long mix(long value) {
        long h = value;
        h = (h ^ (h >>> 33)) * 0xff51afd7ed558ccdL;
        h = (h ^ (h >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return h ^ (h >>> 33);
    }
}
