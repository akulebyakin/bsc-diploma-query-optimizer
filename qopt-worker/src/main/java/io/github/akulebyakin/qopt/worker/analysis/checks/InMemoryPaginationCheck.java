package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.EntityMapping;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;

/**
 * C15 {@code IN_MEMORY_PAGINATION} ({@code docs/checks/README.md}), with the mapping report (ADR 0064) telling which
 * join is a collection: an endpoint counts the rows of an entity's table (a {@code Page}) and reads that table joined
 * with one of its collections without {@code LIMIT}/{@code OFFSET}. Hibernate cannot limit rows of a collection fetch
 * in SQL, so it reads every row and pages in memory (warning HHH90003004, earlier HHH000104).
 */
public final class InMemoryPaginationCheck implements MappingCheck {

    public static final String TYPE = "IN_MEMORY_PAGINATION";

    private static final String GUARD = "hibernate.query.fail_on_pagination_over_collection_fetch";

    @Override
    public List<CheckFinding> check(MappingReport report, List<FingerprintGroup> groups) {
        List<CheckFinding> findings = new ArrayList<>();
        Set<List<String>> seen = new LinkedHashSet<>();
        for (AssociationMapping a : report.associations()) {
            if (!a.collection()) {
                continue;
            }
            Optional<EntityMapping> owner = report.entities().stream()
                    .filter(e -> e.name().equals(a.entity())).findFirst();
            if (owner.isEmpty()) {
                continue;
            }
            String ownerTable = owner.get().table();
            String child = a.joinTable() != null ? a.joinTable() : a.targetTable();
            for (FingerprintGroup g : groups) {
                String sql = g.sql();
                if (g.endpoint() == null || !Mappings.read(sql) || SqlShapes.count(sql) || SqlShapes.paged(sql)
                        || !SqlShapes.mentionsTable(sql, ownerTable) || !SqlShapes.mentionsTable(sql, child)
                        || !sql.toLowerCase(Locale.ROOT).contains(" join ")) {
                    continue;
                }
                Optional<FingerprintGroup> count = groups.stream()
                        .filter(c -> Objects.equals(c.endpoint(), g.endpoint()) && SqlShapes.count(c.sql())
                                && SqlShapes.mentionsTable(c.sql(), ownerTable))
                        .findFirst();
                if (count.isEmpty() || !seen.add(List.of(g.endpoint(), g.fingerprint()))) {
                    continue;
                }
                String name = Mappings.simple(a.entity()) + "." + a.attribute();
                findings.add(new CheckFinding(TYPE, g.endpoint(), g.fingerprint(), sql, g.calls(), g.durationNanos(),
                        0.0, g.location(), null, List.of(
                        Fact.of("collection", "Collection fetched with the page", name),
                        Fact.of("count_statement", "Count of the page", SqlShapes.shorten(count.get().sql(), 160)),
                        Fact.of("limit", "LIMIT/OFFSET in this statement", "none"),
                        Fact.of("guard", GUARD, Mappings.setting(report, GUARD)),
                        Fact.of("advice", "Fix", "Page in two queries: select one page of " + Mappings.simple(a.entity())
                                + " ids (with LIMIT), then load those rows with JOIN FETCH of " + a.attribute()
                                + ". Set " + GUARD + "=true so such a query fails in tests instead of reading every"
                                + " row."),
                        Fact.of("no_suggestion_reason", "Why no verified suggestion",
                                "The two-query after-variant is not built yet (batch 2); the replay can measure it"
                                        + " once it is."))));
            }
        }
        return findings;
    }
}
