package io.github.akulebyakin.qopt.compare;

import java.util.List;

/**
 * What the collector reported for one measured run. A test can call the measured work several times, and a short
 * scenario is started several times in one run; everything is added up here and divided by the starts for a report.
 *
 * @param starts     how often the scenario was started
 * @param runs       how often the measured work ran
 * @param statements number of SQL statements
 * @param rowsRead   rows the application read; null if a statement did not count them
 * @param sql        text of every statement in order, without values
 */
record RunFigures(int starts, int runs, long durationNanos, long databaseNanos, int statements, Long rowsRead,
                  List<String> sql) {

    RunFigures {
        sql = List.copyOf(sql);
    }

    /** Time of the measured work per start of the scenario. */
    double millis() {
        return durationNanos / 1e6 / starts;
    }

    double databaseMillis() {
        return databaseNanos / 1e6 / starts;
    }

    double statementsPerStart() {
        return (double) statements / starts;
    }

    double rowsPerStart() {
        return (double) rowsRead / starts;
    }
}
