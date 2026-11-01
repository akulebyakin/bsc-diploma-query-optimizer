package io.github.akulebyakin.qopt.replay.params;

import io.github.akulebyakin.qopt.protocol.LengthBucket;

/** Builds LIKE patterns from sampled values. Pure functions. */
public final class LikePatterns {

    private LikePatterns() {
    }

    /**
     * Prefix length for a pattern {@code prefix + '%'} whose total length falls into {@code bucket}: the preferred
     * length clamped to the bucket's range. {@link LengthBucket#NOT_APPLICABLE} keeps the preferred length.
     */
    public static int prefixLength(int preferred, LengthBucket bucket) {
        return switch (bucket) {
            case NOT_APPLICABLE -> preferred;
            case EMPTY -> 0;
            case UP_TO_8 -> clamp(preferred, 0, 7);
            case UP_TO_32 -> clamp(preferred, 8, 31);
            case UP_TO_255 -> clamp(preferred, 32, 254);
            case LONGER -> Math.max(preferred, 255);
        };
    }

    /** {@code escape(prefix of value) + '%'}; a value shorter than the prefix length is used whole. */
    public static String prefixPattern(String value, int prefixLength) {
        int end = value.offsetByCodePoints(0, Math.min(prefixLength, value.codePointCount(0, value.length())));
        return escape(value.substring(0, end)) + "%";
    }

    /** Escapes {@code \}, {@code %} and {@code _} with a backslash, so the text matches literally. */
    public static String escape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
