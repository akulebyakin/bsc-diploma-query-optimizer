package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.EntityMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.Fetch;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * A01 {@code EAGER_FETCH} ({@code docs/checks/README.md}): an association that Hibernate loads together with its owner
 * every time ({@code FetchType.EAGER}, the JPA default of {@code @ManyToOne} and {@code @OneToOne}), and the trace
 * shows a load that the association caused. Eager loading cannot be switched off per query and is a frequent cause of
 * N+1 and of joins nobody needs.
 *
 * <p>A SELECT that only reads the associated table proves nothing: it may be a direct find by id. Two shapes count:
 * <ul>
 *   <li>the SELECT starts from the owner's table and joins the associated table and selects its columns;</li>
 *   <li>the SELECT starts from the associated table and follows a read of the owner in the same request, with nothing
 *       but other such loads in between and from the same place in the code (Hibernate sends both inside one call of
 *       the application).</li>
 * </ul>
 * One finding per association, attached to the most expensive statement of that evidence. An eager mapping without
 * evidence gives no finding (ADR 0064).
 */
public final class EagerFetchCheck implements MappingCheck {

    public static final String TYPE = "EAGER_FETCH";

    private static final int MAX_ENDPOINTS = 5;

    /** Statement and endpoint of a load that followed its owner. */
    private record Load(String fingerprint, String endpoint) {
    }

    private final Map<AssociationMapping, Set<Load>> followed = new HashMap<>();

    @Override
    public void acceptRequest(MappingReport report, List<StatementRow> request) {
        Set<String> loaded = new HashSet<>(); // tables read by the current call of the application
        StatementRow owner = null;
        for (StatementRow row : request) {
            Optional<String> root = Mappings.read(row.sql()) ? SqlShapes.firstTable(row.sql()) : Optional.empty();
            if (root.isEmpty()) {
                owner = null;
                loaded.clear();
                continue;
            }
            boolean caused = false;
            if (owner != null && Objects.equals(owner.location(), row.location())) {
                for (AssociationMapping a : report.associations()) {
                    if (a.fetch() == Fetch.EAGER && same(root.get(), table(a))
                            && ownerTable(report, a).filter(t -> loaded.stream().anyMatch(l -> same(l, t))).isPresent()) {
                        followed.computeIfAbsent(a, k -> new HashSet<>())
                                .add(new Load(row.fingerprint(), row.endpoint()));
                        caused = true;
                    }
                }
            }
            if (!caused) {
                loaded.clear();
                owner = row;
            }
            loaded.add(root.get());
        }
    }

    @Override
    public List<CheckFinding> check(MappingReport report, List<FingerprintGroup> groups,
                                    Map<String, Long> endpointTotals) {
        List<CheckFinding> findings = new ArrayList<>();
        for (AssociationMapping a : report.associations()) {
            Optional<String> ownerTable = ownerTable(report, a);
            if (a.fetch() != Fetch.EAGER || ownerTable.isEmpty()) {
                continue;
            }
            Set<Load> loads = followed.getOrDefault(a, Set.of());
            List<FingerprintGroup> evidence = groups.stream()
                    .filter(g -> loads.contains(new Load(g.fingerprint(), g.endpoint())) || joined(g.sql(),
                            ownerTable.get(), table(a)))
                    .toList();
            Mappings.costliest(evidence, g -> true).ifPresent(g -> findings.add(finding(a, g, evidence,
                    !joined(g.sql(), ownerTable.get(), table(a)))));
        }
        return findings;
    }

    private static CheckFinding finding(AssociationMapping a, FingerprintGroup g, List<FingerprintGroup> evidence,
                                        boolean separate) {
        String name = Mappings.simple(a.entity()) + "." + a.attribute();
        long executions = evidence.stream().mapToLong(FingerprintGroup::calls).sum();
        Set<String> endpoints = evidence.stream().map(FingerprintGroup::endpoint).filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        String advice = a.collection()
                ? "Remove fetch = FetchType.EAGER from " + name + " (collections are LAZY by default) and load"
                + " the collection where a use case needs it: JOIN FETCH, @EntityGraph"
                + (a.batchSize() > 0 ? "." : ", or @BatchSize to load it for many owners at once.")
                : "Declare " + kindAnnotation(a) + "(fetch = FetchType.LAZY) on " + name + " and fetch it where a"
                + " use case needs it: JOIN FETCH or @EntityGraph.";
        List<Fact> facts = new ArrayList<>(List.of(
                Fact.of("association", "Association", name),
                Fact.of("kind", "Kind", a.kind()),
                Fact.of("fetch", "Fetch", "EAGER" + (a.collection() ? "" : " (JPA default for to-one)")),
                Fact.of("table", "Loaded table", table(a)),
                Fact.of("evidence", "Seen as", separate ? "a separate query right after its owner"
                        : "a join in the query of its owner"),
                Fact.of("statements", "Queries loading it", evidence.size()),
                Fact.of("executions", "Their executions", executions)));
        if (!endpoints.isEmpty()) {
            facts.add(Fact.of("used_in", "Check after the change", endpoints.stream().limit(MAX_ENDPOINTS)
                    .collect(Collectors.joining(", ")) + (endpoints.size() > MAX_ENDPOINTS
                    ? " and " + (endpoints.size() - MAX_ENDPOINTS) + " more" : "")));
        }
        facts.add(Fact.of("advice", "Fix", advice));
        facts.add(Fact.of("no_suggestion_reason", "Why no verified suggestion", Mappings.NO_SUGGESTION));
        return new CheckFinding(TYPE, null, g.fingerprint(), g.sql(), g.calls(), g.durationNanos(), null,
                g.location(), name, facts);
    }

    /** The table whose rows the association loads: the join table when it has one. */
    private static String table(AssociationMapping a) {
        return a.joinTable() != null ? a.joinTable() : a.targetTable();
    }

    private static Optional<String> ownerTable(MappingReport report, AssociationMapping a) {
        return report.entities().stream().filter(e -> e.name().equals(a.entity())).findFirst()
                .map(EntityMapping::table);
    }

    private static boolean joined(String sql, String ownerTable, String table) {
        return Mappings.read(sql) && !SqlShapes.count(sql)
                && SqlShapes.firstTable(sql).filter(t -> same(t, ownerTable)).isPresent()
                && SqlShapes.fetchesTable(sql, SqlShapes.bareName(SqlShapes.unquote(table)));
    }

    private static boolean same(String a, String b) {
        return SqlShapes.bareName(SqlShapes.unquote(a)).equalsIgnoreCase(SqlShapes.bareName(SqlShapes.unquote(b)));
    }

    private static String kindAnnotation(AssociationMapping a) {
        return switch (a.kind()) {
            case ONE_TO_ONE -> "@OneToOne";
            default -> "@ManyToOne";
        };
    }
}
