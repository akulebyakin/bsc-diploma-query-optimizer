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
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

import org.junit.jupiter.api.Test;

/** ADR 0064: the mapping checks and the causes they add to trace findings, on PetClinic-shaped data. */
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
    static final String PET_BY_ID = "select p1_0.id,p1_0.type_id from pets p1_0 where p1_0.id=?";
    static final String VISITS = "select v1_0.id from visits v1_0 where v1_0.pet_id=?";

    static final Map<String, Long> TOTALS = Map.of("GET /owners", 4_000L, "GET /vets", 10_000L);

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

    private static List<CheckFinding> eager(Trace trace) {
        EagerFetchCheck check = new EagerFetchCheck();
        MappingReport report = report(false, Map.of());
        trace.requests().forEach(r -> check.acceptRequest(report, r));
        return check.check(report, trace.groups(), TOTALS);
    }

    @Test
    void aSeparateLoadRightAfterTheOwnerProvesAnEagerAssociation() {
        List<CheckFinding> findings = eager(new Trace()
                .add("r1", "GET /pets", PET_BY_ID, 1).add("r1", "GET /pets", TYPES, 2));

        assertThat(findings).extracting(CheckFinding::subject).containsExactly("Pet.type");
        CheckFinding type = findings.getFirst();
        assertThat(type.type()).isEqualTo("EAGER_FETCH");
        assertThat(type.endpoint()).isNull();
        assertThat(type.shareOfEndpointTime()).isNull();
        assertThat(type.sql()).isEqualTo(TYPES);
        assertThat(fact(type, "fetch")).isEqualTo("EAGER (JPA default for to-one)");
        assertThat(fact(type, "table")).isEqualTo("types");
        assertThat(fact(type, "evidence")).isEqualTo("a separate query right after its owner");
        assertThat(fact(type, "executions")).isEqualTo("2");
        assertThat(fact(type, "used_in")).isEqualTo("GET /pets");
        assertThat(fact(type, "advice")).contains("@ManyToOne(fetch = FetchType.LAZY) on Pet.type");
        endsWithAdvice(type);
    }

    @Test
    void aSeparateLoadOfAnEagerCollectionAdvisesToBatchIt() {
        assertThat(eager(new Trace().add("r1", "GET /owners", "select o1_0.id from owners o1_0 where o1_0.id=?", 1)
                .add("r1", "GET /owners", "select p1_0.owner_id,p1_0.id from pets p1_0 where p1_0.owner_id=?", 1)))
                .singleElement().satisfies(f -> {
                    assertThat(f.subject()).isEqualTo("Owner.pets");
                    assertThat(fact(f, "advice")).contains("Remove fetch = FetchType.EAGER from Owner.pets")
                            .contains("@BatchSize");
                });
    }

    @Test
    void theJoinTableOfAnEagerCollectionIsTheLoadedTable() {
        assertThat(eager(new Trace().add("r1", "GET /vets", "select v1_0.id from vets v1_0", 1)
                .add("r1", "GET /vets", VET_JOIN, 3))).singleElement().satisfies(f -> {
                    assertThat(f.subject()).isEqualTo("Vet.specialties");
                    assertThat(fact(f, "table")).isEqualTo("vet_specialties");
                });
    }

    @Test
    void aJoinInTheQueryOfTheOwnerCostsNoExtraQueryAndIsNotFound() {
        assertThat(eager(new Trace().add("r1", "GET /owners", PAGE_JOIN, 1))).isEmpty();
    }

    @Test
    void aQueryThatOnlyReadsTheTargetTableProvesNothing() {
        assertThat(eager(new Trace().add("r1", "GET /types/{id}", TYPES, 5))).as("direct find by id").isEmpty();
        assertThat(eager(new Trace().add("r1", "GET /pets", PET_BY_ID, 1).add("r1", "GET /pets", VISITS, 1)
                .add("r1", "GET /pets", TYPES, 1))).as("another query in between").isEmpty();
        assertThat(eager(new Trace().add("r1", "GET /pets", PET_BY_ID, 1).add("r2", "GET /pets", TYPES, 1)))
                .as("another request").isEmpty();
        assertThat(eager(new Trace().add("r1", "GET /pets", PET_BY_ID, 1)
                .add("r1", "GET /pets", TYPES, new StatementRow.Location("com.example.TypeService", "find", 9))))
                .as("another place in the code").isEmpty();
        assertThat(eager(new Trace().add("r1", "GET /pets", "select p1_0.id from pets p1_0 join types t1_0"
                + " on t1_0.id=p1_0.type_id where t1_0.name=?", 1))).as("a join that only filters").isEmpty();
    }

    @Test
    void lazyAssociationsAndWritesAreNotFound() {
        assertThat(eager(new Trace().add("r1", "GET /visits", PET_BY_ID, 1).add("r1", "GET /visits", VISITS, 1)
                .add("r2", "POST /types", "insert into types (id,name) values (?,?)", 1))).isEmpty();
    }

    // C17 OPEN_SESSION_IN_VIEW

    @Test
    void openSessionInViewIsFoundOnceOnTheCostliestSelect() {
        List<FingerprintGroup> groups = List.of(group("GET /owners", TYPES, 2_000), group("GET /vets", VET_JOIN, 5_000),
                group("POST /owners", PlanAndCatalogChecksTest.INSERT_OWNER, 9_000));

        List<CheckFinding> findings = new OpenSessionInViewCheck().check(report(true, Map.of()), groups, TOTALS);

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("OPEN_SESSION_IN_VIEW");
            assertThat(f.sql()).isEqualTo(VET_JOIN);
            assertThat(f.shareOfEndpointTime()).as("a setting has no time of its own").isNull();
            assertThat(f.subject()).isEqualTo("spring.jpa.open-in-view");
            assertThat(fact(f, "lazy_associations")).isEqualTo("1");
            assertThat(fact(f, "endpoints")).isEqualTo("3");
            endsWithAdvice(f);
        });
        assertThat(new OpenSessionInViewCheck().check(report(false, Map.of()), groups, TOTALS)).isEmpty();
        assertThat(new OpenSessionInViewCheck().check(report(true, Map.of()), List.of(), TOTALS)).isEmpty();
    }

    @Test
    void openSessionInViewCountsOnlyHttpEndpoints() {
        FingerprintGroup request = group("GET /owners", TYPES, 2_000);
        FingerprintGroup job = group("JOB VisitReminderJob.run", VET_JOIN, 9_000);
        FingerprintGroup listener = group("KAFKA visits", VET_JOIN, 8_000);
        OpenSessionInViewCheck check = new OpenSessionInViewCheck();

        assertThat(check.check(report(true, Map.of()), List.of(request, job, listener), TOTALS)).singleElement()
                .satisfies(f -> {
                    assertThat(f.sql()).isEqualTo(TYPES);
                    assertThat(fact(f, "endpoints")).isEqualTo("1");
                });
        assertThat(check.check(report(true, Map.of()), List.of(job, listener), TOTALS)).isEmpty();
    }

    @Test
    void theServiceIsAFactAndPartOfTheSubject() {
        List<FingerprintGroup> groups = List.of(group("GET /owners", COUNT, 1_000), group("GET /owners", PAGE_JOIN, 3_000));
        CheckFinding page = new InMemoryPaginationCheck().check(report(true, Map.of()), groups, TOTALS).getFirst();
        CheckFinding setting = new OpenSessionInViewCheck().check(report(true, Map.of()), groups, TOTALS).getFirst();

        assertThat(page.ofService("visits").subject()).isEqualTo("visits: " + page.fingerprint());
        assertThat(setting.ofService("visits").subject()).isEqualTo("visits: spring.jpa.open-in-view");
        assertThat(fact(setting.ofService("visits"), "service")).isEqualTo("visits");
        endsWithAdvice(setting.ofService("visits"));
    }

    // C15 IN_MEMORY_PAGINATION

    @Test
    void aCountedEndpointThatJoinsACollectionWithoutLimitIsFound() {
        List<FingerprintGroup> groups = List.of(group("GET /owners", COUNT, 1_000),
                group("GET /owners", PAGE_JOIN, 3_000), group("GET /vets", VET_JOIN, 1_000));

        List<CheckFinding> findings = new InMemoryPaginationCheck().check(report(false, Map.of()), groups, TOTALS);

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("IN_MEMORY_PAGINATION");
            assertThat(f.endpoint()).isEqualTo("GET /owners");
            assertThat(f.sql()).isEqualTo(PAGE_JOIN);
            assertThat(f.shareOfEndpointTime()).isEqualTo(0.75);
            assertThat(fact(f, "collection")).isEqualTo("Owner.pets");
            assertThat(fact(f, "guard")).isEqualTo("not set");
            endsWithAdvice(f);
        });
    }

    @Test
    void aPagedJoinOrAnEndpointWithoutCountIsNotFound() {
        MappingReport report = report(false, Map.of());
        assertThat(new InMemoryPaginationCheck().check(report, List.of(group("GET /owners", PAGE_JOIN, 3_000)),
                TOTALS))
                .isEmpty();
        assertThat(new InMemoryPaginationCheck().check(report, List.of(group("GET /owners", COUNT, 1_000),
                group("GET /owners", PAGE_JOIN + " offset ? rows fetch first ? rows only", 3_000)), TOTALS))
                .isEmpty();
        assertThat(new InMemoryPaginationCheck().check(report, List.of(group("GET /owners", COUNT, 1_000),
                new FingerprintGroup("f", null, PAGE_JOIN, 1, 1, StatementRow.Location.UNKNOWN)), TOTALS))
                .isEmpty();
    }

    @Test
    void theCountMustBelongToTheReportedQuery() {
        String byIds = "select o1_0.id,p1_0.id from owners o1_0 left join pets p1_0 on o1_0.id=p1_0.owner_id"
                + " where o1_0.id in (?)";
        String otherFilter = PAGE_JOIN.replace("last_name like ? escape ?", "city=?");
        String childFirst = "select p1_0.id,o1_0.id from pets p1_0 join owners o1_0 on o1_0.id=p1_0.owner_id"
                + " where o1_0.last_name like ? escape ?";
        for (String sql : List.of(byIds, otherFilter, childFirst)) {
            assertThat(new InMemoryPaginationCheck().check(report(false, Map.of()),
                    List.of(group("GET /owners", COUNT, 1_000), group("GET /owners", sql, 3_000)), TOTALS)).as(sql)
                    .isEmpty();
        }
        String count = "select count(o1_0.id) from owners o1_0 where o1_0.id in (?)";
        assertThat(new InMemoryPaginationCheck().check(report(false, Map.of()),
                List.of(group("GET /owners", count, 1_000), group("GET /owners", byIds, 3_000)), TOTALS))
                .as("rows of known ids").isEmpty();
    }

    // causes of C05 and C06

    static CheckFinding writeFinding(String kind, String table) {
        return new CheckFinding(WriteOneByOneCheck.TYPE, "POST /owners", "f", "UPDATE".equals(kind)
                ? "update " + table + " set note=? where id=?" : "insert into " + table, 30, 30_000, 0.5,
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
    void theCauseKeepsTheSuggestionAndReplacesOnlyTheAdvice() {
        Recommendation suggestion = Recommendation.batchWrite("insert into visits (id) values (?)", 15, "request");
        CheckFinding finding = new CheckFinding(WriteOneByOneCheck.TYPE, "POST /visits", "f",
                "insert into visits (id) values (?)", 15, 1, 1.0, StatementRow.Location.UNKNOWN, null,
                List.of(Fact.of("statement_kind", "Statement", "INSERT"), Fact.of("table", "Table", "visits"),
                        Fact.of("jdbc_batch_size", "JDBC batch size", 1), Fact.of("advice", "Fix", "generic")),
                suggestion);

        CheckFinding explained = MappingCauses.explain(finding, report(false, Map.of()), List.of());

        assertThat(explained.suggestion()).isSameAs(suggestion);
        assertThat(fact(explained, "jdbc_batch_size")).isEqualTo("1");
        assertThat(fact(explained, "advice")).contains("hibernate.jdbc.batch_size (10 to 50)");
        assertThat(explained.facts().getLast().name()).isEqualTo("advice");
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
        CheckFinding other = new CheckFinding("REPEATED_QUERY", null, "f", "select 1", 1, 1, 0.0,
                StatementRow.Location.UNKNOWN, null, List.of());
        assertThat(MappingCauses.explain(other, report(true, Map.of()), List.of())).isSameAs(other);
    }

    @Test
    void mappingChecksAreRegisteredAndCanBeSwitchedOff() {
        assertThat(Checks.mappingChecks(CheckProperties.defaults())).hasSize(3);
        assertThat(Checks.mappingChecks(CheckProperties.disabled())).isEmpty();
        assertThat(Mappings.simple("Model$Owner")).isEqualTo("Owner");
        assertThat(Mappings.batching(report(false, Map.of("hibernate.jdbc.batch_size", "abc")))).isFalse();
    }

    // ADR 0105: one-to-one and two associations with one table

    private static final EntityMapping ORDER = new EntityMapping("Order", "com.example.Order", "orders",
            IdGeneration.IDENTITY, null, 0, 0);

    private static MappingReport shop(AssociationMapping... associations) {
        return new MappingReport(1, "shop", "0.1.0", 0, "Hibernate 6.6.53.Final", false, Map.of(), List.of(ORDER, OWNER),
                List.of(associations));
    }

    private static List<CheckFinding> eager(MappingReport report, Trace trace) {
        EagerFetchCheck check = new EagerFetchCheck();
        trace.requests().forEach(r -> check.acceptRequest(report, r));
        return check.check(report, trace.groups(), Map.of());
    }

    private static AssociationMapping toOne(String attribute, String table, String mappedBy, String key) {
        return new AssociationMapping("Order", attribute, AssociationKind.ONE_TO_ONE, Fetch.EAGER, table, null, 0,
                mappedBy, Fetch.LAZY, key);
    }

    private static final String READ_ORDER = "select o1_0.id from orders o1_0 where o1_0.id=?";

    @Test
    void aLazyOneToOneWithoutTheForeignKeyIsExplained() {
        AssociationMapping label = toOne("label", "labels", "order", "order_id");
        String load = "select l1_0.id from labels l1_0 where l1_0.order_id=?";
        assertThat(eager(shop(label), new Trace().add("r1", "GET /orders", READ_ORDER, 1)
                .add("r1", "GET /orders", load, 1))).singleElement().satisfies(f -> {
                    assertThat(fact(f, "fetch")).isEqualTo("EAGER, although the code says LAZY");
                    assertThat(fact(f, "advice")).startsWith("fetch = FetchType.LAZY has no effect here")
                            .contains("@EntityGraph").contains("@MapsId");
                });
        assertThat(Mappings.inverseOneToOne(shop(label), load)).contains(label);
        assertThat(Mappings.inverseOneToOne(shop(label), "select l1_0.id from labels l1_0 where l1_0.id=?")).isEmpty();
        assertThat(Mappings.inverseOneToOne(shop(toOne("label", "labels", null, "order_id")), load)).isEmpty();
    }

    @Test
    void aLoadCountsForTheAssociationWhoseColumnItCompares() {
        MappingReport report = shop(toOne("label", "documents", "order", "order_id"),
                toOne("contract", "documents", null, "id"));
        Trace trace = new Trace().add("r1", "GET /orders", READ_ORDER, 1)
                .add("r1", "GET /orders", "select d1_0.id from documents d1_0 where d1_0.id=?", 1);
        assertThat(eager(report, trace)).extracting(CheckFinding::subject).containsExactly("Order.contract");
    }

    @Test
    void twoAssociationsThatFitTheSameLoadAreOneFinding() {
        MappingReport report = shop(toOne("homeAddress", "addresses", null, "id"),
                toOne("workAddress", "addresses", null, "id"),
                new AssociationMapping("Owner", "address", AssociationKind.ONE_TO_ONE, Fetch.EAGER, "addresses", null, 0,
                        null, Fetch.EAGER, "id"));
        Trace trace = new Trace().add("r1", "GET /orders", READ_ORDER, 1)
                .add("r1", "GET /orders", "select a1_0.id from addresses a1_0 where a1_0.id=?", 2);
        assertThat(eager(report, trace)).extracting(CheckFinding::subject)
                .containsExactly("Order.homeAddress or Order.workAddress");
    }
}
