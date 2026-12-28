package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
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

    Trace add(String requestId, String endpoint, String sql, StatementRow.Location location) {
        requests.computeIfAbsent(requestId, k -> new ArrayList<>()).add(new StatementRow(nextId++, requestId, endpoint,
                100_000, sql, StatementFingerprint.of(sql), location, 1));
        return this;
    }

    /** One execution at a given time, with the rows it read and those that the previous run read too. */
    Trace add(String requestId, String endpoint, String sql, long startedAtMillis, Long rows, Long repeated) {
        requests.computeIfAbsent(requestId, k -> new ArrayList<>()).add(new StatementRow(nextId++, requestId, endpoint,
                100_000, sql, StatementFingerprint.of(sql), LOCATION, 1, startedAtMillis, rows, repeated, null, null));
        return this;
    }

    /** One execution in the transaction with this number. */
    Trace inTransaction(int transaction, String requestId, String endpoint, String sql, long startedAtMillis) {
        requests.computeIfAbsent(requestId, k -> new ArrayList<>()).add(new StatementRow(nextId++, requestId, endpoint,
                100_000, sql, StatementFingerprint.of(sql), LOCATION, 1, startedAtMillis, null, null, null,
                transaction));
        return this;
    }

    /** One execution of a service of the project. */
    Trace addOf(String service, String requestId, String endpoint, String sql, long startedAtMillis) {
        requests.computeIfAbsent(requestId, k -> new ArrayList<>()).add(new StatementRow(nextId++, requestId, endpoint,
                100_000, sql, StatementFingerprint.of(sql), LOCATION, 1, startedAtMillis, null, null, service, null));
        return this;
    }

    Collection<List<StatementRow>> requests() {
        return requests.values();
    }

    /** One group per statement and endpoint, like the repository. */
    List<FingerprintGroup> groups() {
        Map<List<String>, List<StatementRow>> rows = new LinkedHashMap<>();
        requests.values().forEach(request -> request.forEach(r -> rows
                .computeIfAbsent(List.of(r.fingerprint(), r.endpoint()), k -> new ArrayList<>()).add(r)));
        return rows.values().stream().map(g -> new FingerprintGroup(g.get(0).fingerprint(), g.get(0).endpoint(),
                g.get(0).sql(), g.size(), 100_000L * g.size(), g.get(0).location())).toList();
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
