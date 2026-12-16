package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * C05 {@code WRITE_ONE_BY_ONE} ({@code docs/checks/README.md}): one INSERT, UPDATE or DELETE fingerprint runs at
 * least {@code threshold} times in a request and every execution has JDBC batch size 1, so the writes go to the
 * database one round trip each. With Hibernate this means {@code hibernate.jdbc.batch_size} is not set or batching is
 * disabled (e.g. by an IDENTITY key on inserts).
 */
public final class WriteOneByOneCheck implements RequestCheck {

    public static final String TYPE = "WRITE_ONE_BY_ONE";

    private final int threshold;
    private final Map<Accumulator.Key, Accumulator> accumulators = new LinkedHashMap<>();

    public WriteOneByOneCheck(int threshold) {
        if (threshold < 2) {
            throw new IllegalArgumentException("threshold must be at least 2");
        }
        this.threshold = threshold;
    }

    @Override
    public void acceptRequest(List<StatementRow> request) {
        for (Map.Entry<String, List<StatementRow>> e : Accumulator.byFingerprint(request).entrySet()) {
            List<StatementRow> repeats = e.getValue();
            StatementRow first = repeats.get(0);
            if (repeats.size() < threshold || SqlShapes.writeKind(first.sql()).isEmpty()
                    || repeats.stream().anyMatch(r -> r.batchSize() > 1)) {
                continue;
            }
            accumulators.computeIfAbsent(new Accumulator.Key(first.endpoint(), e.getKey()),
                    k -> new Accumulator(first.sql())).add(repeats);
        }
    }

    @Override
    public List<CheckFinding> findings(Map<String, Long> endpointTotals) {
        List<CheckFinding> findings = new ArrayList<>();
        accumulators.forEach((key, acc) -> {
            String kind = SqlShapes.writeKind(acc.sql).orElseThrow();
            String table = SqlShapes.writtenTable(acc.sql).orElse("?");
            String advice = "INSERT".equals(kind)
                    ? "Enable JDBC batching: spring.jpa.properties.hibernate.jdbc.batch_size (10 to 50) and"
                    + " hibernate.order_inserts=true. With GenerationType.IDENTITY Hibernate cannot batch inserts;"
                    + " use a SEQUENCE key with a pooled optimizer."
                    : "Enable JDBC batching: spring.jpa.properties.hibernate.jdbc.batch_size (10 to 50) and"
                    + " hibernate.order_updates=true, or replace the loop by one bulk " + kind + " ... WHERE.";
            findings.add(new CheckFinding(TYPE, key.endpoint(), key.fingerprint(), acc.sql, acc.executions,
                    acc.durationNanos, Stats.share(acc.durationNanos, endpointTotals.get(key.endpoint())),
                    acc.location(), null, List.of(
                            Fact.of("statement_kind", "Statement", kind),
                            Fact.of("table", "Table", table),
                            Fact.of("repeats_max", "Executions in one request (max)", Stats.max(acc.repeats)),
                            Fact.of("repeats_median", "Executions in one request (median)",
                                    Stats.number(Stats.median(acc.repeats))),
                            Fact.of("affected_requests", "Requests", acc.repeats.size()),
                            Fact.of("jdbc_batch_size", "JDBC batch size", 1),
                            Fact.of("advice", "Fix", advice),
                            Fact.of("no_suggestion_reason", "Why no verified suggestion",
                                    "The fix is a configuration change for writes; the replay runs SELECT statements"
                                            + " only (ADR 0032), so it cannot measure it."))));
        });
        return findings;
    }
}
