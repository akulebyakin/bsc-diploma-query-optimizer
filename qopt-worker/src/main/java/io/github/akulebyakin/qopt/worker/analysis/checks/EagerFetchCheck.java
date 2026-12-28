package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
 * shows extra queries that the association caused. Eager loading cannot be switched off per query and is a frequent
 * cause of N+1.
 *
 * <p>A SELECT that only reads the associated table proves nothing: it may be a direct find by id. It counts when it
 * follows a read of the owner in the same request, with nothing but other such loads in between and from the same place
 * in the code (Hibernate sends both inside one call of the application). A join in the query of the owner does not
 * count: it costs no extra query, and the trace cannot tell whether the page needs the data (ADR 0085).
 *
 * <p>Two associations can lead to the same table, as {@code Order.homeAddress} and {@code Order.workAddress}. A load
 * counts for the association whose key column it compares; if that fits several, for the one whose owner was read
 * before it most often, and on a tie the finding names all of them (ADR 0105).
 *
 * <p>One finding per association, attached to the most expensive statement of that evidence. An eager mapping without
 * evidence gives no finding (ADR 0064).
 */
public final class EagerFetchCheck implements MappingCheck {

    public static final String TYPE = "EAGER_FETCH";

    private static final int MAX_ENDPOINTS = 5;

    /** Statement and endpoint of a load that followed its owner. */
    private record Load(String fingerprint, String endpoint) {
    }

    /** How often a load followed the owner of an association, in the order of the first load. */
    private final Map<Load, Map<AssociationMapping, Integer>> followed = new LinkedHashMap<>();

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
                    if (a.fetch() == Fetch.EAGER && Mappings.sameTable(root.get(), table(a))
                            && (a.keyColumn() == null || SqlShapes.filteredBy(row.sql(), a.keyColumn()))
                            && ownerTable(report, a).filter(t -> loaded.stream().anyMatch(l -> Mappings.sameTable(l, t))).isPresent()) {
                        followed.computeIfAbsent(new Load(row.fingerprint(), row.endpoint()),
                                k -> new LinkedHashMap<>()).merge(a, 1, Integer::sum);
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
        Map<List<AssociationMapping>, Set<Load>> loads = new HashMap<>();
        followed.forEach((load, votes) -> {
            int most = Collections.max(votes.values());
            loads.computeIfAbsent(report.associations().stream()
                    .filter(a -> votes.getOrDefault(a, 0) == most).toList(), k -> new HashSet<>()).add(load);
        });
        List<CheckFinding> findings = new ArrayList<>();
        loads.entrySet().stream()
                .sorted(Comparator.comparingInt(e -> report.associations().indexOf(e.getKey().getFirst())))
                .forEach(e -> {
                    List<FingerprintGroup> evidence = groups.stream()
                            .filter(g -> e.getValue().contains(new Load(g.fingerprint(), g.endpoint())))
                            .toList();
                    Mappings.costliest(evidence, g -> true)
                            .ifPresent(g -> findings.add(finding(e.getKey(), g, evidence)));
                });
        return findings;
    }

    private static CheckFinding finding(List<AssociationMapping> associations, FingerprintGroup g,
                                        List<FingerprintGroup> evidence) {
        AssociationMapping a = associations.getFirst();
        String name = associations.stream().map(EagerFetchCheck::name).collect(Collectors.joining(" or "));
        long executions = evidence.stream().mapToLong(FingerprintGroup::calls).sum();
        Set<String> endpoints = evidence.stream().map(FingerprintGroup::endpoint).filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        boolean declaredLazy = a.declaredFetch() == Fetch.LAZY;
        String advice = a.inverseOneToOne()
                ? "fetch = FetchType.LAZY has no effect here: the foreign key is in " + a.targetTable() + ", so"
                + " Hibernate has to look there whether " + Mappings.simple(a.entity()) + " has a row. Load it in the"
                + " query that reads " + Mappings.simple(a.entity()) + ": JOIN FETCH or @EntityGraph. Or remove "
                + a.attribute() + " from " + Mappings.simple(a.entity()) + " and find it by the shared id (@MapsId on "
                + a.mappedBy() + "). Hibernate's bytecode enhancement makes it lazy as well."
                : declaredLazy
                ? name + " is declared LAZY, but Hibernate loads it at once. Look for @Fetch(FetchMode.JOIN) or a final"
                + " entity class without a proxy, or load it in the query: JOIN FETCH or @EntityGraph."
                : a.collection()
                ? "Remove fetch = FetchType.EAGER from " + name + " (collections are LAZY by default) and load"
                + " the collection where a use case needs it: JOIN FETCH, @EntityGraph"
                + (a.batchSize() > 0 ? "." : ", or @BatchSize to load it for many owners at once.")
                : "Declare " + kindAnnotation(a) + "(fetch = FetchType.LAZY) on " + name + " and fetch it where a"
                + " use case needs it: JOIN FETCH or @EntityGraph.";
        List<Fact> facts = new ArrayList<>(List.of(
                Fact.of("association", "Association", name),
                Fact.of("kind", "Kind", a.kind()),
                Fact.of("fetch", "Fetch", declaredLazy ? "EAGER, although the code says LAZY"
                        : "EAGER" + (a.collection() ? "" : " (JPA default for to-one)")),
                Fact.of("table", "Loaded table", table(a)),
                Fact.of("evidence", "Seen as", "a separate query right after its owner"),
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

    private static String name(AssociationMapping a) {
        return Mappings.simple(a.entity()) + "." + a.attribute();
    }

    private static String kindAnnotation(AssociationMapping a) {
        return switch (a.kind()) {
            case ONE_TO_ONE -> "@OneToOne";
            default -> "@ManyToOne";
        };
    }
}
