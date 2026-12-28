package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.checks.CheckProperties;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Column;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Index;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Table;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.ProblemDraft;
import io.github.akulebyakin.qopt.worker.analysis.JdbcAnalysisDatabase.AnalysisDatabaseException;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Success paths of {@link AnalysisService}: a flagged sequential scan with its index recommendation, the row threshold
 * and the version limit at their exact values, the time limit, and an N+1 fix enriched from the catalog. The metadata
 * repository (JDBC) is mocked; the analysis database is a small in-memory stub.
 */
class AnalysisServiceScenarioTest {

    private static final String FIND_BY_CITY = "select o.id from owners o where o.city = ?";
    private static final String CITY_PLAN = """
            [{"Plan": {"Node Type": "Seq Scan", "Relation Name": "owners", "Schema": "public", "Alias": "o",
                       "Plan Rows": 40, "Filter": "(o.city = $1)"}}]""";
    private static final Instant START = Instant.parse("2026-11-01T12:00:00Z");

    private final AnalysisRepository repository = mock(AnalysisRepository.class);

    private static AnalysisProperties properties(long rowThreshold, Duration maxPlanningTime) {
        return new AnalysisProperties("jdbc:postgresql://copy/db", "u", "p", 10, rowThreshold, Duration.ofSeconds(5),
                maxPlanningTime, 1000, Duration.ofHours(24));
    }

    /** Stub analysis database: one plan for every statement, tables by name, catalog per table name. */
    private static class Catalog implements AnalysisDatabase {
        int version = 18;
        String plan = CITY_PLAN;
        final Map<String, Table> tables = new HashMap<>();
        final Map<String, Map<String, Column>> columns = new HashMap<>();
        final Map<String, String> foreignKeys = new HashMap<>();
        final List<String> failingTables = new ArrayList<>();
        final List<String> explained = new ArrayList<>();
        final List<IndexEntry> catalog = new ArrayList<>();

        Catalog table(Table table, Column... cols) {
            tables.put(table.name(), table);
            Map<String, Column> byName = new HashMap<>();
            for (Column c : cols) {
                byName.put(c.name(), c);
            }
            columns.put(table.name(), byName);
            return this;
        }

        private Table byOid(long oid) {
            return tables.values().stream().filter(t -> t.oid() == oid).findFirst().orElseThrow();
        }

        @Override
        public boolean configured() {
            return true;
        }

        @Override
        public Session open() {
            return new Session() {
                @Override
                public int serverMajorVersion() {
                    return version;
                }

                @Override
                public String explainGenericPlan(String positionalSql) {
                    explained.add(positionalSql);
                    return plan;
                }

                @Override
                public Optional<Table> table(String schema, String relationName) {
                    if (failingTables.contains(relationName)) {
                        throw new AnalysisDatabaseException("catalog query failed for " + relationName, null);
                    }
                    return Optional.ofNullable(tables.get(relationName));
                }

                @Override
                public Map<String, Column> columns(long tableOid) {
                    return columns.get(byOid(tableOid).name());
                }

                @Override
                public List<Index> indexes(long tableOid) {
                    return catalog.stream().filter(i -> i.table().equals(byOid(tableOid).name()))
                            .map(i -> new Index(i.name(), "btree", true, false, List.of(i.signature()),
                                    List.of("text_ops"))).toList();
                }

                @Override
                public List<IndexEntry> indexCatalog() {
                    return catalog;
                }

                @Override
                public Optional<String> referencedTable(long tableOid, String column) {
                    return Optional.ofNullable(foreignKeys.get(byOid(tableOid).name() + "." + column));
                }

                @Override
                public Optional<String> primaryKey(long tableOid) {
                    return Optional.empty();
                }

                @Override
                public boolean references(long tableOid, long referencedOid) {
                    return false;
                }

                @Override
                public List<ForeignKey> foreignKeysWithoutIndex() {
                    return List.of();
                }

                @Override
                public void close() {
                }
            };
        }
    }

    @SuppressWarnings("unchecked")
    private void project(List<StatementRow> request, FingerprintGroup... groups) {
        when(repository.projectExists(1)).thenReturn(true);
        when(repository.counts(eq(1L), any())).thenReturn(new long[] {request.size(), 1});
        when(repository.endpointTotals(eq(1L), any())).thenReturn(Map.of("GET /owners", 1_000_000L));
        when(repository.likeShapes(eq(1L), any(), any())).thenReturn(new IndexAdvisor.LikeShapes(Map.of()));
        when(repository.saveRun(any(), any(), any())).thenAnswer(i -> i.getArgument(0));
        doAnswer(i -> {
            ((Consumer<List<StatementRow>>) i.getArgument(2)).accept(request);
            return null;
        }).when(repository).forEachRequest(eq(1L), any(), any());
        when(repository.fingerprintGroups(eq(1L), any())).thenReturn(List.of(groups));
    }

    private static FingerprintGroup group(String sql, long durationNanos) {
        return new FingerprintGroup(StatementFingerprint.of(sql), "GET /owners", sql, 4, durationNanos, Rows.CONTROLLER);
    }

    private static Column text(String name) {
        return new Column(name, "text", "c", "en_US.utf8");
    }

    private static Column int4(String name) {
        return new Column(name, "int4", null, null);
    }

    private AnalysisService service(AnalysisDatabase database, AnalysisProperties properties, Clock clock) {
        // N+1 and full scan only: the checks of ADR 0050 are tested in the checks package
        return new AnalysisService(repository, database, properties, CheckProperties.disabled(), clock);
    }

    private AnalysisService service(AnalysisDatabase database, AnalysisProperties properties) {
        return service(database, properties, Clock.fixed(START, ZoneOffset.UTC));
    }

    @SuppressWarnings("unchecked")
    private List<ProblemDraft> savedDrafts() {
        ArgumentCaptor<List<ProblemDraft>> drafts = ArgumentCaptor.forClass(List.class);
        verify(repository).saveRun(any(), any(), drafts.capture());
        return drafts.getValue();
    }

    private AnalysisRun savedRun() {
        ArgumentCaptor<AnalysisRun> run = ArgumentCaptor.forClass(AnalysisRun.class);
        verify(repository).saveRun(run.capture(), any(), any());
        return run.getValue();
    }

    @Test
    void largeTableScanBecomesAFullScanProblemWithAnIndexRecommendation() {
        project(List.of(), group(FIND_BY_CITY, 250_000));
        Catalog db = new Catalog().table(new Table(5, "public", "owners", 10_001), int4("id"), text("city"));

        Optional<AnalysisRun> result = service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        AnalysisRun run = savedRun();
        assertThat(result).contains(run);
        assertThat(run.fullScanStatus()).isEqualTo(AnalysisRun.DONE);
        assertThat(run.fullScanNote()).isNull();
        assertThat(run.plansExplained()).isEqualTo(1);
        assertThat(run.plansFailed()).isZero();
        assertThat(run.startedAt()).isEqualTo(START);
        assertThat(db.explained).containsExactly("select o.id from owners o where o.city = $1");
        assertThat(savedDrafts()).singleElement().satisfies(d -> {
            Problem p = d.problem();
            assertThat(p.type()).isEqualTo(Problem.FULL_SCAN);
            assertThat(p.status()).isEqualTo(Problem.OPEN);
            assertThat(p.calls()).isEqualTo(4);
            // 250 us of the endpoint's 1 ms
            assertThat(p.shareOfEndpointTime()).isEqualTo(0.25);
            assertThat(p.fullScan()).isEqualTo(new Problem.FullScan("public", "owners", 10_001, 40, "(o.city = $1)"));
            assertThat(d.recommendations()).singleElement().satisfies(r -> {
                assertThat(r.kind()).isEqualTo(Recommendation.CREATE_INDEX);
                assertThat(r.status()).isEqualTo(Recommendation.UNVERIFIED);
                assertThat(r.indexDdl()).isEqualTo(
                        "CREATE INDEX \"qopt_owners_city_idx\" ON \"public\".\"owners\" (\"city\")");
                assertThat(r.summary()).isEqualTo("Add an index on owners.city");
                assertThat(r.beforeSql()).isEqualTo(FIND_BY_CITY);
            });
        });
    }

    @Test
    void tableAtExactlyTheRowThresholdIsNotFlagged() {
        project(List.of(), group(FIND_BY_CITY, 250_000));
        Catalog db = new Catalog().table(new Table(5, "public", "owners", 10_000), int4("id"), text("city"));

        service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        assertThat(savedDrafts()).isEmpty();
        assertThat(savedRun().plansExplained()).isEqualTo(1);
    }

    @Test
    void scanWithoutAnIndexablePredicateIsAProblemWithoutRecommendation() {
        project(List.of(), group("select o.id from owners o where o.city = ?", 0));
        Catalog db = new Catalog().table(new Table(5, "public", "owners", 50_000), int4("id"), text("city"));
        db.plan = CITY_PLAN.replace("(o.city = $1)", "(lower(o.city) = $1)");

        service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        assertThat(savedDrafts()).singleElement().satisfies(d -> {
            assertThat(d.problem().type()).isEqualTo(Problem.FULL_SCAN);
            // the endpoint total is 1 ms, the group took no measurable time
            assertThat(d.problem().shareOfEndpointTime()).isZero();
            assertThat(d.recommendations()).isEmpty();
        });
    }

    private static final String VISITS_OF_A_CITY =
            "select v.id from visits v join pets p on p.id = v.pet_id where p.city = ?";

    /** Hash join of a few pets with the whole table of visits, which has no condition of its own. */
    private static String joinPlan(long pets, long rows, String condition) {
        return """
                [{"Plan": {"Node Type": "Hash Join", "Join Type": "Inner", "Plan Rows": %d, "Hash Cond": "%s", "Plans": [
                   {"Node Type": "Seq Scan", "Parent Relationship": "Outer", "Relation Name": "visits",
                    "Schema": "public", "Alias": "v", "Plan Rows": 100000},
                   {"Node Type": "Hash", "Parent Relationship": "Inner", "Plan Rows": %d, "Plans": [
                     {"Node Type": "Index Scan", "Parent Relationship": "Outer", "Relation Name": "pets",
                      "Schema": "public", "Alias": "p", "Plan Rows": %d}]}]}}]""".formatted(rows, condition, pets, pets);
    }

    private List<ProblemDraft> scanInAJoin(String plan) {
        project(List.of(), group(VISITS_OF_A_CITY, 250_000));
        Catalog db = new Catalog().table(new Table(6, "public", "visits", 100_000), int4("id"), int4("pet_id"));
        db.plan = plan;
        service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);
        return savedDrafts();
    }

    @Test
    void aJoinWithFewRowsGetsAnIndexOnTheJoinColumn() {
        assertThat(scanInAJoin(joinPlan(20, 200, "(v.pet_id = p.id)"))).singleElement().satisfies(d ->
                assertThat(d.recommendations()).singleElement().satisfies(r -> {
                    assertThat(r.indexDdl()).isEqualTo(
                            "CREATE INDEX \"qopt_visits_pet_id_idx\" ON \"public\".\"visits\" (\"pet_id\")");
                    assertThat(r.summary()).isEqualTo("Add an index on visits.pet_id");
                }));
    }

    @Test
    void aJoinThatNeedsALargePartOfTheTableGetsNoIndex() {
        assertThat(scanInAJoin(joinPlan(20, 40_000, "(v.pet_id = p.id)"))).singleElement().satisfies(d -> {
            assertThat(d.recommendations()).isEmpty();
            assertThat(d.problem().fullScan().noSuggestionReason()).isEqualTo("the join needs about 40% of the table,"
                    + " so an index on pet_id would not be faster than reading the table");
        });
    }

    @Test
    void manyLookupsWithFewResultsGetNoIndexEither() {
        assertThat(scanInAJoin(joinPlan(50_000, 10, "(v.pet_id = p.id)"))).singleElement().satisfies(d ->
                assertThat(d.problem().fullScan().noSuggestionReason()).contains("about 50% of the table"));
    }

    @Test
    void aJoinThatConvertsTheColumnSaysSo() {
        assertThat(scanInAJoin(joinPlan(20, 200, "((v.pet_id)::text = p.code)"))).singleElement().satisfies(d -> {
            assertThat(d.recommendations()).isEmpty();
            assertThat(d.problem().fullScan().noSuggestionReason()).startsWith("the join converts pet_id from int4");
        });
    }

    @Test
    void aCorrelatedSubqueryGetsAnIndexOnItsColumn() {
        assertThat(scanInAJoin("""
                [{"Plan": {"Node Type": "Seq Scan", "Relation Name": "pets", "Schema": "public", "Alias": "p",
                  "Plan Rows": 5, "Plans": [{"Node Type": "Seq Scan", "Parent Relationship": "SubPlan",
                    "Relation Name": "visits", "Schema": "public", "Alias": "v", "Plan Rows": 3,
                    "Filter": "(v.pet_id = p.id)"}]}}]""")).singleElement().satisfies(d ->
                assertThat(d.recommendations()).singleElement().satisfies(r ->
                        assertThat(r.indexDdl()).endsWith("(\"pet_id\")")));
    }

    @Test
    void anIndexOnTheWrongTableIsLinkedWithTheScanThatNeedsIt() {
        project(List.of(), group(FIND_BY_CITY, 250_000), group("select v.id from vets v where v.id = ?", 1_000));
        Catalog db = new Catalog().table(new Table(5, "public", "owners", 50_000), int4("id"), text("city"))
                .table(new Table(6, "public", "vets", 10), int4("id"), text("city"));
        db.catalog.add(new AnalysisDatabase.IndexEntry("public", "owners", "owners_pkey", true, true, true, "", "id"));
        for (String name : List.of("vets_city_idx", "owners_city_idx")) { // the second one was meant for owners
            db.catalog.add(new AnalysisDatabase.IndexEntry("public", "vets", name, false, false, false, "", "city"));
        }

        new AnalysisService(repository, db, properties(10_000, Duration.ofSeconds(60)),
                CheckProperties.defaults(), Clock.fixed(START, ZoneOffset.UTC)).analyze(1);

        List<ProblemDraft> drafts = savedDrafts();
        ProblemDraft wrong = drafts.stream().filter(d -> d.problem().type().equals("DUPLICATE_INDEX")).findFirst()
                .orElseThrow();
        assertThat(wrong.problem().generic().subject()).isEqualTo("public.owners_city_idx");
        ProblemDraft scan = drafts.stream().filter(d -> d.problem().fullScan() != null).findFirst().orElseThrow();
        assertThat(wrong.recommendations()).isNotEmpty().isEqualTo(scan.recommendations());
    }

    @Test
    void sixteenIsTheFirstVersionWithGenericPlans() {
        project(List.of(), group(FIND_BY_CITY, 250_000));
        Catalog db = new Catalog().table(new Table(5, "public", "owners", 50_000), int4("id"), text("city"));
        db.version = AnalysisService.MIN_GENERIC_PLAN_VERSION;

        service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        assertThat(savedRun().fullScanStatus()).isEqualTo(AnalysisRun.DONE);
        assertThat(db.explained).hasSize(1);
    }

    @Test
    void timeLimitStopsPlanningAndMakesTheRunPartial() {
        project(List.of(), group(FIND_BY_CITY, 250_000), group("select o.id from owners o where o.id = ?", 1_000));
        Catalog db = new Catalog().table(new Table(5, "public", "owners", 50_000), int4("id"), text("city"));
        // every clock read advances 40 s: start 0 s, first check 40 s (within 60 s), second check 80 s (past)
        Clock ticking = new Clock() {
            private Instant now = START.minusSeconds(40);

            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                now = now.plusSeconds(40);
                return now;
            }
        };

        service(db, properties(10_000, Duration.ofSeconds(60)), ticking).analyze(1);

        AnalysisRun run = savedRun();
        assertThat(run.fullScanStatus()).isEqualTo(AnalysisRun.PARTIAL);
        assertThat(run.fullScanNote()).isEqualTo(
                "planned 1 of 2 SELECT fingerprints (time limit PT1M); the rest were not checked");
        assertThat(db.explained).containsExactly("select o.id from owners o where o.city = $1");
    }

    @Test
    void nPlusOneFixUsesTheCatalogForeignKeyAndProposesASupportingIndex() {
        project(new Rows().ownerPage("r", 4, 4, 4).list());
        Catalog db = new Catalog().table(new Table(8, "public", "visits", 500), int4("id"), int4("pet_id"));
        db.foreignKeys.put("visits.pet_id", "pets_from_catalog");

        service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        assertThat(savedDrafts()).singleElement().satisfies(d -> {
            assertThat(d.problem().type()).isEqualTo(Problem.N_PLUS_ONE);
            assertThat(d.problem().nPlusOne().repeatMax()).isEqualTo(12);
            assertThat(d.recommendations()).singleElement().satisfies(r -> {
                assertThat(r.kind()).isEqualTo(Recommendation.N_PLUS_ONE_FIX);
                assertThat(r.parentTable()).isEqualTo("pets_from_catalog");
                assertThat(r.association()).isEqualTo("pets_from_catalog -> visits.pet_id");
                assertThat(r.indexDdl()).isEqualTo(
                        "CREATE INDEX \"qopt_visits_pet_id_idx\" ON \"public\".\"visits\" (\"pet_id\")");
                assertThat(r.batchSize()).isEqualTo(16);
            });
        });
    }

    @Test
    void nPlusOneFixWithoutCatalogEntriesFallsBackToTheParentStatement() {
        project(new Rows().ownerPage("r", 4, 4, 4).list());
        Catalog db = new Catalog();

        service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        assertThat(savedDrafts()).singleElement().satisfies(d -> assertThat(d.recommendations()).singleElement()
                .satisfies(r -> {
                    assertThat(r.parentTable()).isEqualTo("pets");
                    assertThat(r.indexDdl()).isNull();
                }));
    }

    @Test
    void childTableWithoutForeignKeyKeepsTheParentStatementButGetsTheIndex() {
        project(new Rows().ownerPage("r", 4, 4, 4).list());
        Catalog db = new Catalog().table(new Table(8, "public", "visits", 500), int4("id"), int4("pet_id"));

        service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        assertThat(savedDrafts()).singleElement().satisfies(d -> assertThat(d.recommendations()).singleElement()
                .satisfies(r -> {
                    assertThat(r.parentTable()).isEqualTo("pets");
                    assertThat(r.indexDdl()).contains("\"pet_id\"");
                }));
    }

    @Test
    void repeatedStatementWithoutATableIsAProblemWithoutFix() {
        Rows rows = new Rows().add("r", Rows.PETS_SQL);
        for (int i = 0; i < 10; i++) {
            rows.add("r", "select pg_sleep(?)");
        }
        project(rows.list());

        service(new Catalog(), properties(10_000, Duration.ofSeconds(60))).analyze(1);

        assertThat(savedDrafts()).singleElement().satisfies(d -> {
            assertThat(d.problem().type()).isEqualTo(Problem.N_PLUS_ONE);
            assertThat(d.recommendations()).isEmpty();
        });
    }

    @Test
    void catalogFailureWhileAddingNPlusOneFixesRestartsThemWithoutTheCatalog() {
        // two N+1 problems: visits (catalog answers) and types (catalog fails); each must be stored exactly once
        Rows rows = new Rows().add("r", Rows.OWNERS_SQL);
        for (int i = 0; i < 10; i++) {
            rows.add("r", "select v.id from visits v where v.pet_id = ?");
        }
        rows.add("r", Rows.PETS_SQL);
        for (int i = 0; i < 10; i++) {
            rows.add("r", "select t.name from types t where t.id = ?");
        }
        project(rows.list());
        Catalog db = new Catalog().table(new Table(8, "public", "visits", 500), int4("id"), int4("pet_id"));
        db.failingTables.add("types");

        service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        AnalysisRun run = savedRun();
        assertThat(run.fullScanStatus()).isEqualTo(AnalysisRun.SKIPPED);
        assertThat(run.fullScanNote()).isEqualTo("analysis database failed: catalog query failed for types");
        List<ProblemDraft> drafts = savedDrafts();
        assertThat(drafts).hasSize(2).allSatisfy(d -> assertThat(d.recommendations()).singleElement()
                .satisfies(r -> assertThat(r.indexDdl()).isNull()));
        assertThat(drafts).extracting(d -> d.recommendations().get(0).childTable())
                .containsExactlyInAnyOrder("visits", "types");
    }

    @Test
    void withoutAnAnalysisDatabaseNPlusOneFixesAreStillProposed() {
        project(new Rows().ownerPage("r", 4, 4, 4).list());
        AnalysisDatabase none = new Catalog() {
            @Override
            public boolean configured() {
                return false;
            }
        };

        service(none, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        assertThat(savedDrafts()).singleElement().satisfies(d -> assertThat(d.recommendations()).singleElement()
                .satisfies(r -> assertThat(r.parentTable()).isEqualTo("pets")));
    }

    @Test
    void endpointWithoutRecordedTimeGetsAZeroShare() {
        project(List.of(), new FingerprintGroup(StatementFingerprint.of(FIND_BY_CITY), "GET /unknown", FIND_BY_CITY, 4,
                250_000, Rows.CONTROLLER));
        Catalog db = new Catalog().table(new Table(5, "public", "owners", 50_000), int4("id"), text("city"));

        service(db, properties(10_000, Duration.ofSeconds(60))).analyze(1);

        assertThat(savedDrafts()).singleElement().satisfies(d -> {
            assertThat(d.problem().endpoint()).isEqualTo("GET /unknown");
            assertThat(d.problem().shareOfEndpointTime()).isZero();
        });
    }
}
