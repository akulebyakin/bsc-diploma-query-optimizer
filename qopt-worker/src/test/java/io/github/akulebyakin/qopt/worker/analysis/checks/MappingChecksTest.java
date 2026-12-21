package io.github.akulebyakin.qopt.worker.analysis.checks;

import static io.github.akulebyakin.qopt.worker.analysis.checks.PlanAndCatalogChecksTest.group;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationKind;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.EntityMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.Fetch;
import io.github.akulebyakin.qopt.protocol.MappingReport.IdGeneration;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

import org.junit.jupiter.api.Test;

/** ADR 0059: the mapping checks and the causes they add to trace findings, on PetClinic-shaped data. */
class MappingChecksTest {

    static final EntityMapping OWNER = new EntityMapping("Owner", "o.Owner", "owners", IdGeneration.IDENTITY, null,
            0, 0);
    static final EntityMapping PET = new EntityMapping("Pet", "o.Pet", "pets", IdGeneration.IDENTITY, null, 0, 0);
    static final EntityMapping VISIT = new EntityMapping("Visit", "o.Visit", "visits", IdGeneration.SEQUENCE,
            "visit_seq", 1, 0);
    static final EntityMapping VET = new EntityMapping("Vet", "o.Vet", "vets", IdGeneration.SEQUENCE, "vets_seq", 50,
            0);
    static final AssociationMapping OWNER_PETS = new AssociationMapping("Owner", "pets", AssociationKind.ONE_TO_MANY,
            Fetch.EAGER, "pets", null, 0);
    static final AssociationMapping PET_TYPE = new AssociationMapping("Pet", "type", AssociationKind.MANY_TO_ONE,
            Fetch.EAGER, "types", null, 0);
    static final AssociationMapping PET_VISITS = new AssociationMapping("Pet", "visits", AssociationKind.ONE_TO_MANY,
            Fetch.LAZY, "visits", null, 0);
    static final AssociationMapping VET_SPECIALTIES = new AssociationMapping("Vet", "specialties",
            AssociationKind.MANY_TO_MANY, Fetch.EAGER, "specialties", "vet_specialties", 0);

    static final String PAGE_JOIN = "select o1_0.id,p1_0.id from owners o1_0 left join pets p1_0 on o1_0.id=p1_0.owner_id"
            + " where o1_0.last_name like ? escape ?";
    static final String COUNT = PlanAndCatalogChecksTest.COUNT;
    static final String TYPES = "select t1_0.id,t1_0.name from types t1_0 where t1_0.id=?";
    static final String VET_JOIN = "select s1_0.vet_id,s1_1.id from vet_specialties s1_0 join specialties s1_1"
            + " on s1_1.id=s1_0.specialty_id where s1_0.vet_id=?";
    static final String VISITS = "select v1_0.id from visits v1_0 where v1_0.pet_id=?";

    static MappingReport report(boolean openInView, Map<String, String> settings) {
        return new MappingReport(1, "petclinic", "0.1.0", 0, "Hibernate 6.6.53.Final", openInView, settings,
                List.of(OWNER, PET, VISIT, VET), List.of(OWNER_PETS, PET_TYPE, PET_VISITS, VET_SPECIALTIES));
    }

    static String fact(CheckFinding f, String name) {
        return f.facts().stream().filter(x -> x.name().equals(name)).map(Fact::value).findFirst().orElse(null);
    }

    static void endsWithAdvice(CheckFinding f) {
        List<Fact> facts = f.facts();
        assertThat(facts.get(facts.size() - 2).name()).isEqualTo("advice");
        assertThat(facts.get(facts.size() - 1).name()).isEqualTo("no_suggestion_reason");
    }

    // A01 EAGER_FETCH

    @Test
    void eagerAssociationsThatTheTraceReadsAreFound() {
        List<FingerprintGroup> groups = List.of(group("GET /owners", TYPES, 2_000), group("GET /owners", TYPES + " ", 9),
                group("GET /vets", VET_JOIN, 5_000), group("GET /owners", PAGE_JOIN, 1_000));

        List<CheckFinding> findings = new EagerFetchCheck().check(report(false, Map.of()), groups);

        assertThat(findings).extracting(CheckFinding::subject)
                .containsExactly("Owner.pets", "Pet.type", "Vet.specialties");
        CheckFinding type = findings.get(1);
        assertThat(type.type()).isEqualTo("EAGER_FETCH");
        assertThat(type.endpoint()).isNull();
        assertThat(type.durationNanos()).isEqualTo(2_000);
        assertThat(fact(type, "fetch")).isEqualTo("EAGER (JPA default for to-one)");
        assertThat(fact(type, "statements")).isEqualTo("2");
        assertThat(fact(type, "advice")).contains("@ManyToOne(fetch = FetchType.LAZY) on Pet.type");
        assertThat(fact(findings.get(2), "table")).isEqualTo("vet_specialties");
        assertThat(fact(findings.get(0), "advice")).contains("Remove fetch = FetchType.EAGER from Owner.pets")
                .contains("@BatchSize");
        findings.forEach(MappingChecksTest::endsWithAdvice);
    }

    @Test
    void eagerAssociationsTheTraceNeverReadsAndLazyOnesAreNotFound() {
        assertThat(new EagerFetchCheck().check(report(false, Map.of()),
                List.of(group("GET /visits", VISITS, 1_000),
                        group("POST /types", "insert into types (id,name) values (?,?)", 1_000)))).isEmpty();
    }

    // C17 OPEN_SESSION_IN_VIEW

    @Test
    void openSessionInViewIsFoundOnceOnTheCostliestSelect() {
        List<FingerprintGroup> groups = List.of(group("GET /owners", TYPES, 2_000), group("GET /vets", VET_JOIN, 5_000),
                group("POST /owners", PlanAndCatalogChecksTest.INSERT_OWNER, 9_000));

        List<CheckFinding> findings = new OpenSessionInViewCheck().check(report(true, Map.of()), groups);

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("OPEN_SESSION_IN_VIEW");
            assertThat(f.sql()).isEqualTo(VET_JOIN);
            assertThat(f.subject()).isEqualTo("spring.jpa.open-in-view");
            assertThat(fact(f, "lazy_associations")).isEqualTo("1");
            assertThat(fact(f, "endpoints")).isEqualTo("3");
            endsWithAdvice(f);
        });
        assertThat(new OpenSessionInViewCheck().check(report(false, Map.of()), groups)).isEmpty();
        assertThat(new OpenSessionInViewCheck().check(report(true, Map.of()), List.of())).isEmpty();
    }

    // C15 IN_MEMORY_PAGINATION

    @Test
    void aCountedEndpointThatJoinsACollectionWithoutLimitIsFound() {
        List<FingerprintGroup> groups = List.of(group("GET /owners", COUNT, 1_000),
                group("GET /owners", PAGE_JOIN, 3_000), group("GET /vets", VET_JOIN, 1_000));

        List<CheckFinding> findings = new InMemoryPaginationCheck().check(report(false, Map.of()), groups);

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("IN_MEMORY_PAGINATION");
            assertThat(f.endpoint()).isEqualTo("GET /owners");
            assertThat(f.sql()).isEqualTo(PAGE_JOIN);
            assertThat(fact(f, "collection")).isEqualTo("Owner.pets");
            assertThat(fact(f, "guard")).isEqualTo("not set");
            endsWithAdvice(f);
        });
    }

    @Test
    void aPagedJoinOrAnEndpointWithoutCountIsNotFound() {
        MappingReport report = report(false, Map.of());
        assertThat(new InMemoryPaginationCheck().check(report, List.of(group("GET /owners", PAGE_JOIN, 3_000))))
                .isEmpty();
        assertThat(new InMemoryPaginationCheck().check(report, List.of(group("GET /owners", COUNT, 1_000),
                group("GET /owners", PAGE_JOIN + " offset ? rows fetch first ? rows only", 3_000)))).isEmpty();
        assertThat(new InMemoryPaginationCheck().check(report, List.of(group("GET /owners", COUNT, 1_000),
                new FingerprintGroup("f", null, PAGE_JOIN, 1, 1, StatementRow.Location.UNKNOWN)))).isEmpty();
    }

    // causes of C05 and C06

    static CheckFinding writeFinding(String kind, String table) {
        return new CheckFinding(WriteOneByOneCheck.TYPE, "POST /owners", "f", "insert into " + table, 30, 30_000, 0.5,
                StatementRow.Location.UNKNOWN, null, List.of(Fact.of("statement_kind", "Statement", kind),
                Fact.of("table", "Table", table), Fact.of("advice", "Fix", "generic"),
                Fact.of("no_suggestion_reason", "Why no verified suggestion", "replay reads only")));
    }

    @Test
    void identityIsNamedAsTheCauseOfInsertsOneByOne() {
        CheckFinding explained = MappingCauses.explain(writeFinding("INSERT", "public.owners"),
                report(false, Map.of("hibernate.jdbc.batch_size", "30")), List.of());

        assertThat(fact(explained, "cause")).startsWith("IDENTITY_BLOCKS_BATCHING: Owner has an IDENTITY id");
        assertThat(fact(explained, "hibernate_batch_size")).isEqualTo("30");
        assertThat(fact(explained, "hibernate_order_inserts")).isEqualTo("not set");
        assertThat(fact(explained, "advice")).contains("GenerationType.SEQUENCE");
        endsWithAdvice(explained);
    }

    @Test
    void missingBatchSizeIsNamedForUpdatesAndKeyAllowsBatching() {
        CheckFinding updates = MappingCauses.explain(writeFinding("UPDATE", "visits"), report(false, Map.of()),
                List.of());
        assertThat(fact(updates, "cause")).isEqualTo("hibernate.jdbc.batch_size is not set above 1");
        assertThat(fact(updates, "hibernate_order_updates")).isEqualTo("not set");
        assertThat(fact(updates, "advice")).contains("bulk UPDATE/DELETE");
        endsWithAdvice(updates);

        CheckFinding unexplained = writeFinding("UPDATE", "visits");
        assertThat(MappingCauses.explain(unexplained, report(false, Map.of("hibernate.jdbc.batch_size", "20")),
                List.of())).isSameAs(unexplained);
        assertThat(MappingCauses.explain(unexplained, null, List.of())).isSameAs(unexplained);
    }

    @Test
    void unpooledSequenceIsNamedForSequenceCallsOfTheSameEndpoint() {
        CheckFinding calls = new CheckFinding(SequencePerRowCheck.TYPE, "POST /visits", "n", "select nextval(?)", 20,
                2_000, 0.1, StatementRow.Location.UNKNOWN, null, List.of(Fact.of("calls_max", "Calls", 20),
                Fact.of("advice", "Fix", "generic"), Fact.of("no_suggestion_reason", "Why", "x")));
        List<FingerprintGroup> groups = List.of(group("POST /visits", "insert into visits (pet_id,id) values (?,?)", 1),
                group("POST /vets", "insert into vets (id) values (?)", 1));

        CheckFinding explained = MappingCauses.explain(calls, report(false, Map.of()), groups);

        assertThat(fact(explained, "cause")).isEqualTo("Sequence ids without pooling: Visit (visit_seq, allocationSize 1)");
        assertThat(fact(explained, "advice")).contains("allocationSize = 50) on Visit");
        endsWithAdvice(explained);
        assertThat(MappingCauses.explain(calls, report(false, Map.of()), List.of())).isSameAs(calls);
    }

    @Test
    void otherFindingsAreLeftAlone() {
        CheckFinding other = new CheckFinding("REPEATED_QUERY", null, "f", "select 1", 1, 1, 0,
                StatementRow.Location.UNKNOWN, null, List.of());
        assertThat(MappingCauses.explain(other, report(true, Map.of()), List.of())).isSameAs(other);
    }

    @Test
    void mappingChecksAreRegisteredAndCanBeSwitchedOff() {
        assertThat(Checks.mappingChecks(CheckProperties.defaults())).hasSize(3);
        assertThat(Checks.mappingChecks(new CheckProperties(false, 20, 1000))).isEmpty();
        assertThat(Mappings.simple("Model$Owner")).isEqualTo("Owner");
        assertThat(Mappings.batching(report(false, Map.of("hibernate.jdbc.batch_size", "abc")))).isFalse();
    }
}
