package io.github.akulebyakin.qopt.api.assistant.service.settings;

import java.util.Locale;

/** Which model of the assistant a setting is for (ADR 0046, ADR 0054). */
public enum ModelSlot {
    /** Asked first. */
    PRIMARY,
    /** Asked when the primary fails after its retry. */
    FALLBACK;

    /** The slot as it appears in a path ({@code primary}, {@code fallback}). */
    public String path() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** @throws IllegalArgumentException for anything but {@code primary} or {@code fallback} */
    public static ModelSlot fromPath(String value) {
        for (ModelSlot slot : values()) {
            if (slot.path().equals(value)) {
                return slot;
            }
        }
        throw new IllegalArgumentException("no slot " + value);
    }
}
