package io.github.akulebyakin.qopt.replay.params;

/**
 * Parameters of the value synthesis (ADR 0005). All are recorded with the result.
 *
 * @param parameterSets    number of parameter sets per statement; one workload execution runs each statement once per set
 * @param seed             seed of the deterministic sampling order
 * @param likePrefixLength preferred prefix length for a LIKE pattern with a trailing {@code %}; clamped to the length
 *                         bucket of the captured shape
 */
public record SynthesisConfig(int parameterSets, long seed, int likePrefixLength) {

    public static final long DEFAULT_SEED = 20261101L;

    public SynthesisConfig {
        if (parameterSets < 1) {
            throw new IllegalArgumentException("parameterSets must be at least 1");
        }
        if (likePrefixLength < 0) {
            throw new IllegalArgumentException("likePrefixLength must not be negative");
        }
    }

    public static SynthesisConfig defaults() {
        return new SynthesisConfig(10, DEFAULT_SEED, 3);
    }

    public SynthesisConfig withParameterSets(int value) {
        return new SynthesisConfig(value, seed, likePrefixLength);
    }

    public SynthesisConfig withSeed(long value) {
        return new SynthesisConfig(parameterSets, value, likePrefixLength);
    }
}
