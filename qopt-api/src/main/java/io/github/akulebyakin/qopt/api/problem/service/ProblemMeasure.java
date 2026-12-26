package io.github.akulebyakin.qopt.api.problem.service;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * The one number that says how large a problem is (ADR 0081), e.g. 44 queries in one request, 22 times or 100,000 rows.
 *
 * @param value the number of the latest detection
 * @param unit  what it counts
 */
public record ProblemMeasure(double value, Unit unit) {

    /** QUERIES in one request, TIMES the statement runs in one request, ROWS read, MILLISECONDS a connection is held. */
    public enum Unit {
        QUERIES, TIMES, ROWS, MILLISECONDS
    }

    private record Source(String fact, Unit unit) {
    }

    /** The fact of the worker behind the number, per check of the catalog; the other checks have none. */
    private static final Map<ProblemType, Source> SOURCES = Map.of(
            ProblemType.CHATTY_REQUEST, new Source("statements_median", Unit.QUERIES),
            ProblemType.REPEATED_QUERY, new Source("repeats_max", Unit.TIMES),
            ProblemType.WRITE_ONE_BY_ONE, new Source("repeats_max", Unit.TIMES),
            ProblemType.SEQUENCE_PER_ROW, new Source("calls_max", Unit.TIMES),
            ProblemType.PAGE_COUNT_SCAN, new Source("table_rows", Unit.ROWS),
            ProblemType.UNBOUNDED_RESULT, new Source("estimated_rows", Unit.ROWS),
            ProblemType.HELD_CONNECTION, new Source("held_median_ms", Unit.MILLISECONDS),
            ProblemType.ROWS_READ_AGAIN, new Source("rows_median", Unit.ROWS));

    /** Names of the facts that hold the number of some check. */
    static Set<String> factNames() {
        return SOURCES.values().stream().map(Source::fact).collect(Collectors.toUnmodifiableSet());
    }

    /** Whether the number of this type is stored as a fact. */
    static boolean fromFacts(ProblemType type) {
        return SOURCES.containsKey(type);
    }

    /** From the facts of one detection by name; null when the type has no number or the value is none. */
    static ProblemMeasure ofFacts(ProblemType type, Map<String, String> facts) {
        Source source = SOURCES.get(type);
        String value = source == null ? null : facts.get(source.fact());
        if (value == null) {
            return null;
        }
        try {
            // the worker writes thousands with commas
            return new ProblemMeasure(new BigDecimal(value.replace(",", "")).doubleValue(), source.unit());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
