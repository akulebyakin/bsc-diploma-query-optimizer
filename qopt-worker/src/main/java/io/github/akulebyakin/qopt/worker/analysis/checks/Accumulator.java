package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/** Per endpoint and fingerprint: repeats per affected request, time, executions and code locations. */
final class Accumulator {

    record Key(String endpoint, String fingerprint) {
        Key {
            Objects.requireNonNull(fingerprint);
        }
    }

    final String sql;
    final List<Integer> repeats = new ArrayList<>();
    final Map<StatementRow.Location, Integer> locations = new LinkedHashMap<>();
    long executions;
    long durationNanos;

    Accumulator(String sql) {
        this.sql = sql;
    }

    void add(List<StatementRow> occurrences) {
        repeats.add(occurrences.size());
        for (StatementRow row : occurrences) {
            executions++;
            durationNanos += row.durationNanos();
            if (row.location() != null && row.location().known()) {
                locations.merge(row.location(), 1, Integer::sum);
            }
        }
    }

    StatementRow.Location location() {
        return locations.isEmpty() ? StatementRow.Location.UNKNOWN : Stats.mostFrequent(locations);
    }

    /** Occurrences of every fingerprint of a request, in order of first appearance. */
    static Map<String, List<StatementRow>> byFingerprint(List<StatementRow> request) {
        Map<String, List<StatementRow>> groups = new LinkedHashMap<>();
        for (StatementRow row : request) {
            groups.computeIfAbsent(row.fingerprint(), k -> new ArrayList<>()).add(row);
        }
        return groups;
    }
}
