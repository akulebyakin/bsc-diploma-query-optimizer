package io.github.akulebyakin.qopt.replay.params;

/**
 * Parameters of the value synthesis (ADR 0005). All are recorded with the result.
 *
 * <p>The collector records parameter shapes, never values (ADR 0004, NFR4), so three kinds of value cannot be sampled
 * from a column and are fixed here (ADR 0005 amendment of 2026-11-28, defect E2E-2): the row limit of
 * {@code LIMIT ?} and {@code FETCH FIRST|NEXT ? ROWS}, the offset of {@code OFFSET ?}, and the number of elements of
 * the array bound to {@code col = any (?)}. Both variants of a replay get the same values; a value the caller supplies
 * for a parameter ({@code FocusedStatement.fixedValues}) wins.
 *
 * @param parameterSets    number of parameter sets per statement; one workload execution runs each statement once per set
 * @param seed             seed of the deterministic sampling order
 * @param likePrefixLength preferred prefix length for a LIKE pattern with a trailing {@code %}; clamped to the length
 *                         bucket of the captured shape
 * @param rowLimit         value of {@code LIMIT ?} and {@code FETCH FIRST ? ROWS}; default {@value #DEFAULT_ROW_LIMIT},
 *                         the default page size of Spring Data
 * @param rowOffset        value of {@code OFFSET ?}; default {@value #DEFAULT_ROW_OFFSET} (the first page)
 * @param arrayElements    number of distinct sampled values in the array of {@code col = any (?)}; default
 *                         {@value #DEFAULT_ARRAY_ELEMENTS}, inside the range of Hibernate batch-fetch sizes the
 *                         platform recommends (16 to 256)
 */
public record SynthesisConfig(int parameterSets, long seed, int likePrefixLength, int rowLimit, int rowOffset,
                              int arrayElements) {

    public static final long DEFAULT_SEED = 20261101L;
    public static final int DEFAULT_ROW_LIMIT = 20;
    public static final int DEFAULT_ROW_OFFSET = 0;
    public static final int DEFAULT_ARRAY_ELEMENTS = 16;

    public SynthesisConfig {
        if (parameterSets < 1) {
            throw new IllegalArgumentException("parameterSets must be at least 1");
        }
        if (likePrefixLength < 0) {
            throw new IllegalArgumentException("likePrefixLength must not be negative");
        }
        if (rowLimit < 1) {
            throw new IllegalArgumentException("rowLimit must be at least 1");
        }
        if (rowOffset < 0) {
            throw new IllegalArgumentException("rowOffset must not be negative");
        }
        if (arrayElements < 1) {
            throw new IllegalArgumentException("arrayElements must be at least 1");
        }
    }

    /** With the default row limit, offset and array size. */
    public SynthesisConfig(int parameterSets, long seed, int likePrefixLength) {
        this(parameterSets, seed, likePrefixLength, DEFAULT_ROW_LIMIT, DEFAULT_ROW_OFFSET, DEFAULT_ARRAY_ELEMENTS);
    }

    public static SynthesisConfig defaults() {
        return new SynthesisConfig(10, DEFAULT_SEED, 3);
    }

    public SynthesisConfig withParameterSets(int value) {
        return new SynthesisConfig(value, seed, likePrefixLength, rowLimit, rowOffset, arrayElements);
    }

    public SynthesisConfig withSeed(long value) {
        return new SynthesisConfig(parameterSets, value, likePrefixLength, rowLimit, rowOffset, arrayElements);
    }
}
