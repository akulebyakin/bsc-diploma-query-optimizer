package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.HashMap;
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

    /** Fact of a finding whose writes no batching setting can join. */
    static final String OWN_TRANSACTIONS = "transactions";

    private final int threshold;
    private final Map<Accumulator.Key, Accumulator> accumulators = new LinkedHashMap<>();
    /** Requests whose writes were in transactions of their own (ADR 0105). */
    private final Map<Accumulator.Key, Integer> separate = new HashMap<>();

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
            Accumulator.Key key = new Accumulator.Key(first.endpoint(), e.getKey());
            accumulators.computeIfAbsent(key, k -> new Accumulator(first.sql())).add(repeats);
            if (StatementRow.inSeparateTransactions(repeats, threshold)) {
                separate.merge(key, 1, Integer::sum);
            }
        }
    }

    @Override
    public List<CheckFinding> findings(Map<String, Long> endpointTotals) {
        List<CheckFinding> findings = new ArrayList<>();
        long places = accumulators.values().stream().map(Accumulator::location).distinct().count();
        accumulators.forEach((key, acc) -> {
            String unit = EndpointKind.unitOf(key.endpoint());
            String kind = SqlShapes.writeKind(acc.sql).orElseThrow();
            String table = SqlShapes.writtenTable(acc.sql).orElse("?");
            boolean ownTransactions = 2 * separate.getOrDefault(key, 0) > acc.repeats.size();
            List<Fact> facts = new ArrayList<>(List.of(
                            Fact.of("statement_kind", "Statement", kind),
                            Fact.of("table", "Table", table),
                            Fact.of("repeats_max", "Executions in one " + unit + " (max)", Stats.max(acc.repeats)),
                            Fact.of("repeats_median", "Executions in one " + unit + " (median)",
                                    Stats.number(Stats.median(acc.repeats))),
                            Fact.of("affected_requests", Stats.units(unit), acc.repeats.size()),
                            Fact.of("jdbc_batch_size", "JDBC batch size", 1)));
            if (ownTransactions) {
                facts.add(Fact.of(OWN_TRANSACTIONS, "Transactions", "each write in its own"));
            }
            facts.add(Fact.of("advice", "Fix", advice(kind, acc, ownTransactions, places == 1)));
            findings.add(finding(key, acc, endpointTotals, facts, acc.sql, Stats.max(acc.repeats), ownTransactions));
        });
        return findings;
    }

    private static String advice(String kind, Accumulator acc, boolean ownTransactions, boolean onlyPlace) {
        if (ownTransactions) {
            return "Each write runs in its own transaction, so no batching setting can help. This can be on purpose: an"
                    + " error then undoes one row only. If it is not, write all rows with one "
                    + ("INSERT".equals(kind) ? "batch in one transaction." : kind + " ... WHERE.")
                    + " An error then undoes all of them.";
        }
        if (!"INSERT".equals(kind) && !SqlShapes.entityWrite(acc.sql)) {
            return "Replace the loop by one " + kind + " ... WHERE for all rows, or send them as one batch with"
                    + " JdbcTemplate.batchUpdate. hibernate.jdbc.batch_size does not apply: this " + kind
                    + " is a query of the application, not a change of an entity.";
        }
        String order = "INSERT".equals(kind) ? "hibernate.order_inserts=true" : "hibernate.order_updates=true";
        String advice = "Enable JDBC batching. " + batching(onlyPlace) + " Set " + order + " as well"
                + ("INSERT".equals(kind) ? "." : ", or replace the loop by one bulk " + kind + " ... WHERE.");
        return "INSERT".equals(kind) ? advice + " With GenerationType.IDENTITY Hibernate cannot batch inserts; use a"
                + " SEQUENCE key with a pooled optimizer." : advice;
    }

    /** Both ways to set the batch size; the one for a single place first if no other place needs it. */
    static String batching(boolean onlyPlace) {
        String here = "session.setJdbcBatchSize(30)";
        String everywhere = "spring.jpa.properties.hibernate.jdbc.batch_size (10 to 50)";
        return onlyPlace
                ? "Only this place writes one by one, so set it there: " + here + ". For the whole application: "
                        + everywhere + "."
                : "For the whole application: " + everywhere + ". For this place only: " + here + ".";
    }

    /**
     * A single-row INSERT gets a {@code BATCH_WRITE} suggestion that the verification replays (ADR 0066); other writes
     * keep advice only, with the reason as the last fact.
     */
    private static CheckFinding finding(Accumulator.Key key, Accumulator acc, Map<String, Long> endpointTotals,
                                        List<Fact> facts, String sql, int rowsPerRequest,
                                        boolean ownTransactions) {
        boolean replayable = InsertShape.of(sql).isPresent() && !ownTransactions;
        List<Fact> all = new ArrayList<>(facts);
        if (!replayable) {
            all.add(Fact.of("no_suggestion_reason", "Why no verified suggestion", ownTransactions
                    ? "One batch would put the writes into one transaction, which changes what an error undoes."
                    : "The replay writes only single-row INSERTs with one placeholder per column (ADR 0066); this"
                            + " statement is another write, so it cannot measure the fix."));
        }
        return new CheckFinding(TYPE, key.endpoint(), key.fingerprint(), sql, acc.executions, acc.durationNanos,
                Stats.share(acc.durationNanos, endpointTotals.get(key.endpoint())), acc.location(), null, all,
                replayable ? Recommendation.batchWrite(sql, rowsPerRequest,
                        EndpointKind.unitOf(key.endpoint())) : null);
    }
}
