package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * C04 {@code CHATTY_REQUEST} ({@code docs/checks/README.md}): the median number of statements per request of an
 * endpoint reaches the threshold. A triage finding: it names the most repeated statements of the endpoint, which
 * includes repeats below the N+1 threshold (PetClinic's {@code pets} query, a known miss of C01). The problem is
 * identified by endpoint and attached to the endpoint's most frequent statement.
 */
public final class ChattyRequestCheck implements RequestCheck {

    public static final String TYPE = "CHATTY_REQUEST";
    static final int TOP = 5;

    private final int threshold;
    private final Map<String, Endpoint> endpoints = new LinkedHashMap<>();

    public ChattyRequestCheck(int threshold) {
        if (threshold < 2) {
            throw new IllegalArgumentException("threshold must be at least 2");
        }
        this.threshold = threshold;
    }

    @Override
    public void acceptRequest(List<StatementRow> request) {
        if (request.isEmpty()) {
            return;
        }
        Endpoint endpoint = endpoints.computeIfAbsent(request.get(0).endpoint(), k -> new Endpoint());
        endpoint.statementsPerRequest.add(request.size());
        for (StatementRow row : request) {
            endpoint.durationNanos += row.durationNanos();
            Statement s = endpoint.statements.computeIfAbsent(row.fingerprint(), k -> new Statement(row.sql()));
            s.executions++;
            if (row.location() != null && row.location().known()) {
                s.locations.merge(row.location(), 1, Integer::sum);
            }
        }
    }

    @Override
    public List<CheckFinding> findings(Map<String, Long> endpointTotals) {
        List<CheckFinding> findings = new ArrayList<>();
        endpoints.forEach((name, e) -> {
            double median = Stats.median(e.statementsPerRequest);
            if (median < threshold) {
                return;
            }
            int requests = e.statementsPerRequest.size();
            String unit = EndpointKind.unitOf(name);
            List<Map.Entry<String, Statement>> ranked = new ArrayList<>(e.statements.entrySet());
            ranked.sort(Comparator.comparingLong((Map.Entry<String, Statement> s) -> s.getValue().executions)
                    .reversed());
            Map.Entry<String, Statement> anchor = ranked.get(0);
            long executions = e.statementsPerRequest.stream().mapToLong(Integer::longValue).sum();
            List<Fact> facts = new ArrayList<>(List.of(
                    Fact.of("statements_median", "Statements per " + unit + " (median)", Stats.number(median)),
                    Fact.of("statements_max", "Statements per " + unit + " (max)", Stats.max(e.statementsPerRequest)),
                    Fact.of("requests", Stats.units(unit), requests),
                    Fact.of("distinct_statements", "Different statements", e.statements.size()),
                    Fact.of("threshold", "Threshold (median)", threshold)));
            for (int i = 0; i < Math.min(TOP, ranked.size()); i++) {
                Statement s = ranked.get(i).getValue();
                facts.add(new Fact("top_" + (i + 1), "Repeated statement " + (i + 1),
                        String.format(Locale.ROOT, "%.1f per %s: %s", (double) s.executions / requests, unit,
                                SqlShapes.shorten(s.sql, 120)), null));
            }
            facts.add(Fact.of("advice", "Fix", "Start with the most repeated statements: a statement repeated per"
                    + " row of an earlier result is an N+1 load (batch fetching or a fetch join), an identical"
                    + " repeat can be read once, and a write per row can be batched."));
            facts.add(Fact.of("no_suggestion_reason", "Why no verified suggestion",
                    "This is a triage finding for the whole endpoint; the fixes belong to the problems of its"
                            + " statements."));
            Statement top = anchor.getValue();
            StatementRow.Location location = top.locations.isEmpty() ? StatementRow.Location.UNKNOWN
                    : Stats.mostFrequent(top.locations);
            findings.add(new CheckFinding(TYPE, name, anchor.getKey(), top.sql, executions, e.durationNanos,
                    Stats.share(e.durationNanos, endpointTotals.get(name)), location, "endpoint", facts));
        });
        return findings;
    }

    private static final class Endpoint {
        final List<Integer> statementsPerRequest = new ArrayList<>();
        final Map<String, Statement> statements = new LinkedHashMap<>();
        long durationNanos;
    }

    private static final class Statement {
        final String sql;
        final Map<StatementRow.Location, Integer> locations = new HashMap<>();
        long executions;

        Statement(String sql) {
            this.sql = sql;
        }
    }
}
