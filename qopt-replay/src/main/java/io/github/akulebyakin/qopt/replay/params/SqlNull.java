package io.github.akulebyakin.qopt.replay.params;

/** A parameter value that is SQL NULL, as captured in the shape; bound with {@code setNull(index, sqlType)}. */
public record SqlNull(int sqlType) {
}
