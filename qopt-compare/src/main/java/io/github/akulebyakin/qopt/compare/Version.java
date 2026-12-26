package io.github.akulebyakin.qopt.compare;

import java.util.Locale;

/** The three processes of a comparison. */
enum Version {
    /** The old version. */
    BEFORE,
    /** The old version once more: shows how much a version differs from itself. */
    CONTROL,
    /** The new version. */
    AFTER;

    /** Name of its container, database and address. */
    String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
