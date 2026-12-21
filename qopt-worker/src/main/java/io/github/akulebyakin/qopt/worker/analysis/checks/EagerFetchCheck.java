package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.Fetch;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;

/**
 * A01 {@code EAGER_FETCH} ({@code docs/checks/README.md}): an association that Hibernate loads together with its owner
 * every time ({@code FetchType.EAGER}, the JPA default of {@code @ManyToOne} and {@code @OneToOne}), and the trace
 * reads its table. Eager loading cannot be switched off per query and is a frequent cause of N+1 and of joins nobody
 * needs. One finding per association, attached to the most expensive SELECT that reads the associated table.
 */
public final class EagerFetchCheck implements MappingCheck {

    public static final String TYPE = "EAGER_FETCH";

    @Override
    public List<CheckFinding> check(MappingReport report, List<FingerprintGroup> groups) {
        List<CheckFinding> findings = new ArrayList<>();
        for (AssociationMapping a : report.associations()) {
            if (a.fetch() != Fetch.EAGER) {
                continue;
            }
            String table = a.joinTable() != null ? a.joinTable() : a.targetTable();
            List<FingerprintGroup> reads = groups.stream()
                    .filter(g -> Mappings.read(g.sql()) && SqlShapes.mentionsTable(g.sql(), table)).toList();
            Optional<FingerprintGroup> anchor = Mappings.costliest(reads, g -> true);
            if (anchor.isEmpty()) {
                continue;
            }
            FingerprintGroup g = anchor.get();
            String name = Mappings.simple(a.entity()) + "." + a.attribute();
            long executions = reads.stream().mapToLong(FingerprintGroup::calls).sum();
            String advice = a.collection()
                    ? "Remove fetch = FetchType.EAGER from " + name + " (collections are LAZY by default) and load"
                    + " the collection where a use case needs it: JOIN FETCH, @EntityGraph"
                    + (a.batchSize() > 0 ? "." : ", or @BatchSize to load it for many owners at once.")
                    : "Declare " + kindAnnotation(a) + "(fetch = FetchType.LAZY) on " + name + " and fetch it where a"
                    + " use case needs it: JOIN FETCH or @EntityGraph.";
            findings.add(new CheckFinding(TYPE, null, g.fingerprint(), g.sql(), g.calls(), g.durationNanos(), 0.0,
                    g.location(), name, List.of(
                    Fact.of("association", "Association", name),
                    Fact.of("kind", "Kind", a.kind()),
                    Fact.of("fetch", "Fetch", "EAGER" + (a.collection() ? "" : " (JPA default for to-one)")),
                    Fact.of("table", "Loaded table", table),
                    Fact.of("statements", "SELECT statements reading it", reads.size()),
                    Fact.of("executions", "Their executions", executions),
                    Fact.of("advice", "Fix", advice),
                    Fact.of("no_suggestion_reason", "Why no verified suggestion", Mappings.NO_SUGGESTION))));
        }
        return findings;
    }

    private static String kindAnnotation(AssociationMapping a) {
        return switch (a.kind()) {
            case ONE_TO_ONE -> "@OneToOne";
            default -> "@ManyToOne";
        };
    }
}
