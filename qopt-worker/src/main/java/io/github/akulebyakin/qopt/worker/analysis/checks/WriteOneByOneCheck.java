package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import io.github.akulebyakin.qopt.replay.params.InsertShape;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;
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
            String unit = EndpointKind.unitOf(key.endpoint());
            String kind = SqlShapes.writeKind(acc.sql).orElseThrow();
            String table = SqlShapes.writtenTable(acc.sql).orElse("?");
            String advice = "INSERT".equals(kind)
                    ? "Enable JDBC batching: spring.jpa.properties.hibernate.jdbc.batch_size (10 to 50) and"
                    + " hibernate.order_inserts=true. With GenerationType.IDENTITY Hibernate cannot batch inserts;"
                    + " use a SEQUENCE key with a pooled optimizer."
                    : "Enable JDBC batching: spring.jpa.properties.hibernate.jdbc.batch_size (10 to 50) and"
                    + " hibernate.order_updates=true, or replace the loop by one bulk " + kind + " ... WHERE.";
            findings.add(finding(key, acc, endpointTotals, List.of(
                            Fact.of("statement_kind", "Statement", kind),
                            Fact.of("table", "Table", table),
                            Fact.of("repeats_max", "Executions in one " + unit + " (max)", Stats.max(acc.repeats)),
                            Fact.of("repeats_median", "Executions in one " + unit + " (median)",
                                    Stats.number(Stats.median(acc.repeats))),
                            Fact.of("affected_requests", Stats.units(unit), acc.repeats.size()),
                            Fact.of("jdbc_batch_size", "JDBC batch size", 1),
                            Fact.of("advice", "Fix", advice)), acc.sql, Stats.max(acc.repeats)));
        });
        return findings;
    }

    /**
     * A single-row INSERT gets a {@code BATCH_WRITE} suggestion that the verification replays (ADR 0066); other writes
     * keep advice only, with the reason as the last fact.
     */
    private static CheckFinding finding(Accumulator.Key key, Accumulator acc, Map<String, Long> endpointTotals,
                                        List<Fact> facts, String sql, int rowsPerRequest) {
        boolean replayable = InsertShape.of(sql).isPresent();
        List<Fact> all = new ArrayList<>(facts);
        if (!replayable) {
            all.add(Fact.of("no_suggestion_reason", "Why no verified suggestion",
                    "The replay writes only single-row INSERTs with one placeholder per column (ADR 0066); this"
                            + " statement is another write, so it cannot measure the fix."));
        }
        return new CheckFinding(TYPE, key.endpoint(), key.fingerprint(), sql, acc.executions, acc.durationNanos,
                Stats.share(acc.durationNanos, endpointTotals.get(key.endpoint())), acc.location(), null, all,
                replayable ? Recommendation.batchWrite(sql, rowsPerRequest,
                        EndpointKind.unitOf(key.endpoint())) : null);
    }
}
