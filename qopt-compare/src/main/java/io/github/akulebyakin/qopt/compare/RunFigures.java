package io.github.akulebyakin.qopt.compare;

import java.util.List;

/**
 * What the collector reported for one start of the scenario. A test can call the measured work several times; its runs
 * are added up.
 *
 * @param runs       how often the measured work ran
 * @param statements number of SQL statements
 * @param rowsRead   rows the application read; null if a statement did not count them
 * @param sql        text of every statement in order, without values
 */
record RunFigures(int runs, long durationNanos, long databaseNanos, int statements, Long rowsRead, List<String> sql) {

    RunFigures {
        sql = List.copyOf(sql);
    }

    double millis() {
        return durationNanos / 1e6;
    }
}
