package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.EntityMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.IdGeneration;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;

/**
 * Names the cause of a trace finding from the mapping report (ADR 0064): which entity, generator or setting makes
 * writes go one by one (C05, with C10 {@code IDENTITY_BLOCKS_BATCHING} as its cause) or sequence calls go one per row
 * (C06). The finding keeps its type; facts are added before the advice, and the advice names the entity.
 */
public final class MappingCauses {

    private MappingCauses() {
    }

    /** The finding with the causes the report explains, or unchanged. */
    public static CheckFinding explain(CheckFinding finding, MappingReport report, List<FingerprintGroup> groups) {
        if (report == null) {
            return finding;
        }
        return switch (finding.type()) {
            case WriteOneByOneCheck.TYPE -> writes(finding, report);
            case SequencePerRowCheck.TYPE -> sequences(finding, report, groups);
            default -> finding;
        };
    }

    private static CheckFinding writes(CheckFinding finding, MappingReport report) {
        String table = value(finding, "table").orElse("?");
        boolean insert = value(finding, "statement_kind").filter("INSERT"::equals).isPresent();
        if (value(finding, WriteOneByOneCheck.OWN_TRANSACTIONS).isPresent()
                || (!insert && !SqlShapes.entityWrite(finding.sql()))) {
            return finding; // no setting of Hibernate batches these writes (ADR 0105)
        }
        Optional<EntityMapping> entity = Mappings.entityOf(report, table);
        List<Fact> causes = new ArrayList<>();
        causes.add(Fact.of("hibernate_batch_size", "hibernate.jdbc.batch_size",
                Mappings.setting(report, "hibernate.jdbc.batch_size")));
        String order = insert ? "hibernate.order_inserts" : "hibernate.order_updates";
        causes.add(Fact.of(insert ? "hibernate_order_inserts" : "hibernate_order_updates", order,
                Mappings.setting(report, order)));
        String advice;
        if (insert && entity.isPresent() && entity.get().idGeneration() == IdGeneration.IDENTITY) {
            String name = Mappings.simple(entity.get().name());
            causes.add(Fact.of("cause", "Cause", "IDENTITY_BLOCKS_BATCHING: " + name + " has an IDENTITY id, so"
                    + " Hibernate inserts each row alone to learn its id; batching settings cannot help"));
            advice = "Map the id of " + name + " with GenerationType.SEQUENCE and a pooled optimizer"
                    + " (@SequenceGenerator allocationSize 50, sequence INCREMENT BY 50), then enable"
                    + " spring.jpa.properties.hibernate.jdbc.batch_size (10 to 50) and " + order + "=true.";
        } else if (!Mappings.batching(report)) {
            causes.add(Fact.of("cause", "Cause", "hibernate.jdbc.batch_size is not set above 1"));
            boolean onlyPlace = value(finding, "advice").filter(a -> a.contains("Only this place")).isPresent();
            advice = WriteOneByOneCheck.batching(onlyPlace) + " Set " + order + "=true as well"
                    + (insert ? "." : ", or replace the loop by one bulk UPDATE/DELETE ... WHERE.");
        } else {
            return finding; // batching is on and the key allows it: the mapping does not explain the finding
        }
        return withCauses(finding, causes, advice);
    }

    private static CheckFinding sequences(CheckFinding finding, MappingReport report, List<FingerprintGroup> groups) {
        List<EntityMapping> unpooled = report.entities().stream()
                .filter(e -> e.idGeneration() == IdGeneration.SEQUENCE && e.allocationSize() <= 1)
                .filter(e -> groups.stream().anyMatch(g -> Objects.equals(g.endpoint(), finding.endpoint())
                        && SqlShapes.writeKind(g.sql()).filter("INSERT"::equals).isPresent()
                        && SqlShapes.writtenTable(g.sql()).map(t -> Mappings.entityOf(report, t))
                        .flatMap(o -> o).filter(e::equals).isPresent()))
                .toList();
        if (unpooled.isEmpty()) {
            return finding;
        }
        String names = unpooled.stream().map(e -> Mappings.simple(e.name()) + " (" + e.sequence()
                + ", allocationSize " + e.allocationSize() + ")").collect(Collectors.joining(", "));
        return withCauses(finding, List.of(Fact.of("cause", "Cause", "Sequence ids without pooling: " + names)),
                "Set @SequenceGenerator(allocationSize = 50) on " + unpooled.stream()
                        .map(e -> Mappings.simple(e.name())).collect(Collectors.joining(", "))
                        + " and ALTER SEQUENCE ... INCREMENT BY 50, so one call reserves 50 ids.");
    }

    private static Optional<String> value(CheckFinding finding, String name) {
        return finding.facts().stream().filter(f -> f.name().equals(name)).map(Fact::value).findFirst();
    }

    /** Replaces the advice and puts the causes before it; a suggestion of the finding stays (ADR 0066). */
    private static CheckFinding withCauses(CheckFinding finding, List<Fact> causes, String advice) {
        List<Fact> facts = new ArrayList<>(finding.facts());
        int at = facts.stream().map(Fact::name).toList().indexOf("advice");
        Fact old = facts.get(at);
        facts.set(at, new Fact(old.name(), old.label(), advice, old.unit()));
        facts.addAll(at, causes);
        return new CheckFinding(finding.type(), finding.endpoint(), finding.fingerprint(), finding.sql(),
                finding.calls(), finding.durationNanos(), finding.shareOfEndpointTime(), finding.location(),
                finding.subject(), facts, finding.suggestion());
    }
}
