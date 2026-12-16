package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.Problem;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/** Synthetic requests for the request checks; every statement takes 0.1 ms. */
final class Trace {

    static final StatementRow.Location LOCATION = new StatementRow.Location("com.example.Service", "run", 7);

    private final Map<String, List<StatementRow>> requests = new LinkedHashMap<>();
    private long nextId = 1;

    Trace add(String requestId, String endpoint, String sql, int times) {
        return add(requestId, endpoint, sql, times, 1);
    }

    Trace add(String requestId, String endpoint, String sql, int times, int batchSize) {
        for (int i = 0; i < times; i++) {
            requests.computeIfAbsent(requestId, k -> new ArrayList<>()).add(new StatementRow(nextId++, requestId,
                    endpoint, 100_000, sql, StatementFingerprint.of(sql), LOCATION, batchSize));
        }
        return this;
    }

    List<CheckFinding> run(RequestCheck check) {
        requests.values().forEach(check::acceptRequest);
        return check.findings(Map.of());
    }

    static String fact(CheckFinding finding, String name) {
        return finding.facts().stream().filter(f -> f.name().equals(name)).map(Problem.Fact::value).findFirst()
                .orElseThrow(() -> new AssertionError("no fact " + name + " in " + finding.facts()));
    }
}
