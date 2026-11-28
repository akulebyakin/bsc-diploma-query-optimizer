package io.github.akulebyakin.qopt.replay.params;

/** What the column inference found out about one placeholder (1-based JDBC index). */
public sealed interface ParameterBinding {

    int index();

    /** Predicate operator class around a placeholder; it decides how a value is synthesized. */
    enum Operator { EQUALS, COMPARISON, BETWEEN, IN, LIKE, ANY }

    /**
     * The placeholder is compared with a column.
     *
     * @param occurrence position among placeholders of the same predicate ({@code IN} list, {@code BETWEEN} bounds)
     */
    record Column(int index, ColumnRef column, Operator operator, int occurrence) implements ParameterBinding {
        @Override
        public String toString() {
            return "$" + index + ": " + column + " " + operator + (occurrence > 0 ? " #" + occurrence : "");
        }
    }

    /**
     * {@code LIMIT ?}, {@code OFFSET ?} or {@code FETCH FIRST ? ROWS}: no column to sample from; the value comes from
     * {@link SynthesisConfig} unless the caller supplies one.
     */
    record Pagination(int index, String clause) implements ParameterBinding {
        @Override
        public String toString() {
            return "$" + index + ": " + clause;
        }
    }

    /** The placeholder could not be related to a column; verification must be refused unless a fixed value is given. */
    record Unresolved(int index, String reason) implements ParameterBinding {
        @Override
        public String toString() {
            return "$" + index + ": unresolved (" + reason + ")";
        }
    }
}
