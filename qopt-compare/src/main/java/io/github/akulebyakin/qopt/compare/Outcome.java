package io.github.akulebyakin.qopt.compare;

/** What a comparison says about the new version, the most serious first. */
public enum Outcome {
    /** The result differs, whatever the speed. */
    DIFFERENT_RESULT,
    /** The old version differs from itself, so no other answer can be trusted. */
    TOO_NOISY,
    SLOWER,
    FASTER,
    NO_DIFFERENCE,
    /** The range of the times is too wide to decide. */
    INCONCLUSIVE
}
