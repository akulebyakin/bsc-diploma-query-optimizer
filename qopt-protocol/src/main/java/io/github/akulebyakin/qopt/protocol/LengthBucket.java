package io.github.akulebyakin.qopt.protocol;

/** Coarse length of a character or binary parameter; exact lengths are not sent. */
public enum LengthBucket {
    NOT_APPLICABLE,
    EMPTY,
    UP_TO_8,
    UP_TO_32,
    UP_TO_255,
    LONGER;

    /** Bucket for a value of the given length (characters or bytes). */
    public static LengthBucket of(int length) {
        if (length < 0) {
            throw new IllegalArgumentException("length must not be negative");
        }
        if (length == 0) {
            return EMPTY;
        }
        if (length <= 8) {
            return UP_TO_8;
        }
        if (length <= 32) {
            return UP_TO_32;
        }
        if (length <= 255) {
            return UP_TO_255;
        }
        return LONGER;
    }
}
