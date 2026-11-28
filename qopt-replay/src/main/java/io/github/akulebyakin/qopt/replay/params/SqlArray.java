package io.github.akulebyakin.qopt.replay.params;

import java.util.Arrays;
import java.util.Objects;

/**
 * A synthesized SQL array for {@code col = any (?)}: the element type as PostgreSQL names it (for
 * {@code Connection.createArrayOf}) and the sampled elements. The JDBC array is created only when the value is bound,
 * so the value itself stays comparable and has a stable text for the digest of the parameter sets.
 */
public record SqlArray(String elementType, Object[] elements) {

    public SqlArray {
        Objects.requireNonNull(elementType, "elementType");
        elements = elements.clone();
    }

    @Override
    public Object[] elements() {
        return elements.clone();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SqlArray other && elementType.equals(other.elementType)
                && Arrays.equals(elements, other.elements);
    }

    @Override
    public int hashCode() {
        return 31 * elementType.hashCode() + Arrays.hashCode(elements);
    }

    @Override
    public String toString() {
        return elementType + "[]" + Arrays.toString(elements);
    }
}
