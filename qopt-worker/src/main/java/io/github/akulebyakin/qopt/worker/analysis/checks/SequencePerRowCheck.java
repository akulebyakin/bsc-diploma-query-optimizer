package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * C06 {@code SEQUENCE_PER_ROW} ({@code docs/checks/README.md}): {@code select nextval(...)} runs at least
 * {@code threshold} times in a request, i.e. one round trip per new id. Hibernate's pooled optimizer needs one call
 * per {@code allocationSize} ids. The collector replaces the sequence name (a literal) by {@code ?}, so the calls of
 * different sequences share one fingerprint and the facts cannot name the sequence.
 */
public final class SequencePerRowCheck implements RequestCheck {

    public static final String TYPE = "SEQUENCE_PER_ROW";

    private final int threshold;
    private final Map<Accumulator.Key, Accumulator> accumulators = new LinkedHashMap<>();

    public SequencePerRowCheck(int threshold) {
        if (threshold < 2) {
            throw new IllegalArgumentException("threshold must be at least 2");
        }
        this.threshold = threshold;
    }

    @Override
    public void acceptRequest(List<StatementRow> request) {
        for (Map.Entry<String, List<StatementRow>> e : Accumulator.byFingerprint(request).entrySet()) {
            List<StatementRow> calls = e.getValue();
            StatementRow first = calls.get(0);
            if (calls.size() >= threshold && SqlShapes.nextval(first.sql())) {
                accumulators.computeIfAbsent(new Accumulator.Key(first.endpoint(), e.getKey()),
                        k -> new Accumulator(first.sql())).add(calls);
            }
        }
    }

    @Override
    public List<CheckFinding> findings(Map<String, Long> endpointTotals) {
        List<CheckFinding> findings = new ArrayList<>();
        accumulators.forEach((key, acc) -> {
            String unit = EndpointKind.unitOf(key.endpoint());
            findings.add(new CheckFinding(TYPE, key.endpoint(), key.fingerprint(),
                acc.sql, acc.executions, acc.durationNanos,
                Stats.share(acc.durationNanos, endpointTotals.get(key.endpoint())), acc.location(), null, List.of(
                        Fact.of("calls_max", "Sequence calls in one " + unit + " (max)", Stats.max(acc.repeats)),
                        Fact.of("calls_median", "Sequence calls in one " + unit + " (median)",
                                Stats.number(Stats.median(acc.repeats))),
                        Fact.of("affected_requests", Stats.units(unit), acc.repeats.size()),
                        Fact.of("advice", "Fix", "Use a pooled optimizer: @SequenceGenerator(allocationSize = 50)"
                                + " and ALTER SEQUENCE ... INCREMENT BY 50, so one call reserves 50 ids. The"
                                + " allocation size and the sequence increment must be equal."),
                        Fact.of("no_suggestion_reason", "Why no verified suggestion",
                                "The fix is a mapping and sequence change; the replay runs the recorded SELECT"
                                        + " statements, so it cannot measure fewer sequence calls."))));
        });
        return findings;
    }
}
