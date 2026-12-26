package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import io.github.akulebyakin.qopt.worker.analysis.Fingerprints;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * C03 {@code REPEATED_QUERY} ({@code docs/checks/README.md}): within one request, a SELECT without placeholders runs
 * at least twice. Without placeholders the repeats are textually identical, so the result can only differ if the
 * request wrote in between; a request with any INSERT, UPDATE or DELETE between the first and the last repeat is not
 * counted. Parameterised repeats are left to C01 and C04, because equal values cannot be told from different ones.
 */
public final class RepeatedQueryCheck implements RequestCheck {

    public static final String TYPE = "REPEATED_QUERY";

    private final Map<Accumulator.Key, Accumulator> accumulators = new LinkedHashMap<>();

    @Override
    public void acceptRequest(List<StatementRow> request) {
        for (Map.Entry<String, List<StatementRow>> e : Accumulator.byFingerprint(request).entrySet()) {
            List<StatementRow> repeats = e.getValue();
            StatementRow first = repeats.get(0);
            if (repeats.size() < 2 || !Fingerprints.isQuery(first.sql()) || Fingerprints.placeholders(first.sql()) > 0
                    || writeBetween(request, first, repeats.get(repeats.size() - 1))) {
                continue;
            }
            accumulators.computeIfAbsent(new Accumulator.Key(first.endpoint(), e.getKey()),
                    k -> new Accumulator(first.sql())).add(repeats);
        }
    }

    private static boolean writeBetween(List<StatementRow> request, StatementRow first, StatementRow last) {
        int from = request.indexOf(first);
        int to = request.lastIndexOf(last);
        for (int i = from + 1; i < to; i++) {
            if (SqlShapes.writeKind(request.get(i).sql()).isPresent()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public List<CheckFinding> findings(Map<String, Long> endpointTotals) {
        List<CheckFinding> findings = new ArrayList<>();
        accumulators.forEach((key, acc) -> {
            String unit = EndpointKind.unitOf(key.endpoint());
            long redundant = acc.executions - acc.repeats.size();
            findings.add(new CheckFinding(TYPE, key.endpoint(), key.fingerprint(), acc.sql, acc.executions,
                    acc.durationNanos, Stats.share(acc.durationNanos, endpointTotals.get(key.endpoint())),
                    acc.location(), null, List.of(
                            Fact.of("repeats_max", "Executions in one " + unit + " (max)", Stats.max(acc.repeats)),
                            Fact.of("repeats_median", "Executions in one " + unit + " (median)",
                                    Stats.number(Stats.median(acc.repeats))),
                            Fact.of("affected_requests", Stats.units(unit) + " with repeats", acc.repeats.size()),
                            Fact.of("redundant_executions", "Executions that repeat an earlier one", redundant),
                            Fact.of("advice", "Fix",
                                    "Read the result once per " + unit + " and reuse it (a local variable"
                                            + ("request".equals(unit) ? ", a request-scoped bean" : "")
                                            + " or the second-level cache)."),
                            Fact.of("no_suggestion_reason", "Why no verified suggestion",
                                    "The fix removes executions in application code; the replay measures SQL"
                                            + " statements, so the effect is the count of removed executions."))));
        });
        return findings;
    }
}
