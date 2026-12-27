package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.ParamShape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The parameters that are set on one prepared statement, until it is executed. As in JDBC they stay for the next
 * execution. Of a batch only the first set is described. Used by one thread at a time, like the statement itself.
 */
final class BoundParameters {

    /** More parameters than a PostgreSQL statement can have; a wrong index is left to the driver. */
    private static final int MAX_INDEX = 65_535;

    private String[] setters = new String[4];
    private Object[] values = new Object[4];
    private Object[] types = new Object[4];
    private int highest;
    private int batched;
    private List<ParamShape> firstOfBatch;

    /** Notes a call of a setter; {@code type} is its JDBC type argument or null. */
    void set(int index, String setter, Object value, Object type) {
        if (index < 1 || index > MAX_INDEX) {
            return;
        }
        if (index > setters.length) {
            int length = Math.max(index, 2 * setters.length);
            setters = Arrays.copyOf(setters, length);
            values = Arrays.copyOf(values, length);
            types = Arrays.copyOf(types, length);
        }
        setters[index - 1] = setter;
        values[index - 1] = value;
        types[index - 1] = type;
        highest = Math.max(highest, index);
    }

    void clear() {
        Arrays.fill(setters, 0, highest, null);
        Arrays.fill(values, 0, highest, null);
        Arrays.fill(types, 0, highest, null);
        highest = 0;
    }

    void addBatch() {
        if (batched++ == 0) {
            firstOfBatch = current();
        }
    }

    /** Ends the batch and returns the number of its parameter sets; {@link #shapes} still describes its first set. */
    int endBatch() {
        int size = batched;
        batched = 0;
        return size;
    }

    /** Shapes of an execution: of the first set if it was a batch, otherwise of what is set now. */
    List<ParamShape> shapes(boolean batch) {
        return batch && firstOfBatch != null ? firstOfBatch : current();
    }

    private List<ParamShape> current() {
        if (highest == 0) {
            return List.of();
        }
        List<ParamShape> shapes = new ArrayList<>(highest);
        for (int i = 0; i < highest; i++) {
            if (setters[i] != null) {
                shapes.add(ParamShapes.shape(i + 1, setters[i], values[i], types[i]));
            }
        }
        return shapes;
    }
}
