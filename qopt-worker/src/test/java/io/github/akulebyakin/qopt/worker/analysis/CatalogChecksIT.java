package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The checks of the catalog (ADR 0050, {@code docs/checks/README.md}) on the PetClinic spike of
 * {@link PetClinicAnalysisIT}: the owner list runs 21 and 24 statements per request, above the chatty threshold of
 * 20, so the run stores one {@code CHATTY_REQUEST} problem whose facts are read back in order. Needs Docker.
 */
class CatalogChecksIT extends AbstractWorkerIT {

    static final String ANALYSIS_URL = createDatabase("petclinic_checks_copy",
            "/petclinic/schema.sql", "/petclinic/scale-data.sql", "/checks/foreign-keys.sql");

    @DynamicPropertySource
    static void analysisDatabase(DynamicPropertyRegistry registry) {
        registry.add("qopt.analysis.jdbc-url", () -> ANALYSIS_URL);
        registry.add("qopt.analysis.username", AbstractWorkerIT::databaseUser);
        registry.add("qopt.analysis.password", AbstractWorkerIT::databasePassword);
    }

    @Autowired
    AnalysisService service;

    private long storeSpike() {
        long project = fixtures.project("petclinic");
        SpikeBatches s = SpikeBatches.start();
        fixtures.batch(project, SpikeBatches.ownerList(s, "req-abc", 3, 3, 3, 3, 2));
        fixtures.batch(project, SpikeBatches.ownerList(s, "req-page3", 4, 4, 3, 3, 3));
        fixtures.batch(project, SpikeBatches.ownerPage(s, "req-owner"));
        fixtures.batch(project, SpikeBatches.outsideRequest(s));
        return project;
    }

    @Test
    void theChattyOwnerListIsStoredWithItsFacts() {
        long projectId = storeSpike();
        service.analyze(projectId).orElseThrow();

        List<Problem> chatty = readModelAsOwner().problems(projectId, null, "CHATTY_REQUEST", null);
        assertThat(chatty).hasSize(1);
        Problem p = chatty.getFirst();
        assertThat(p.endpoint()).isEqualTo("GET /owners");
        assertThat(p.status()).isEqualTo(Problem.OPEN);
        assertThat(p.nPlusOne()).isNull();
        assertThat(p.fullScan()).isNull();
        List<String> names = p.generic().facts().stream().map(Problem.Fact::name).toList();
        assertThat(names).startsWith("statements_median", "statements_max", "requests")
                .endsWith("advice", "no_suggestion_reason");
        assertThat(p.generic().facts().getFirst().value()).isEqualTo("22.5");
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM problem_fact", Integer.class))
                .isEqualTo(names.size());
    }

    /** Check C21 (ADR 0098): the pets are joined to their type, but looked up by owner, whose key has an index. */
    @Test
    void foreignKeysWithoutAUsableIndexAreReadFromTheCatalog() {
        try (AnalysisDatabase.Session session = JdbcAnalysisDatabase.openSession(ANALYSIS_URL, databaseUser(),
                databasePassword(), Duration.ofSeconds(10))) {
            assertThat(session.foreignKeysWithoutIndex()).extracting(AnalysisDatabase.ForeignKey::name)
                    .containsExactly("missing_no_index", "missing_partial_index", "missing_second_in_index",
                            "missing_two_columns", "pets_type_id_fkey");
            assertThat(session.foreignKeysWithoutIndex()).filteredOn(k -> k.name().equals("missing_two_columns"))
                    .singleElement().satisfies(k -> {
                        assertThat(k.columns()).containsExactly("c", "d");
                        assertThat(k.table().schema()).isEqualTo("fk");
                        assertThat(k.referencedTable()).isEqualTo("parent");
                    });
        }
        long projectId = storeSpike();
        service.analyze(projectId).orElseThrow();
        assertThat(readModelAsOwner().problems(projectId, null, "FK_WITHOUT_INDEX", null)).isEmpty();
    }

    @Test
    void theNewestMappingReportFeedsTheMappingChecks() {
        // ADR 0064: two reports; the newer one has Owner.pets EAGER and Open Session in View off
        long projectId = storeSpike();
        String older = """
                {"protocolVersion":1,"appName":"petclinic","collectorVersion":"0.1.0","sentAtEpochMillis":0,
                 "ormVersion":null,"openInView":true,"settings":{},"entities":[],"associations":[]}""";
        String newer = """
                {"protocolVersion":1,"appName":"petclinic","collectorVersion":"0.1.0","sentAtEpochMillis":0,
                 "ormVersion":"Hibernate 6.6.53.Final","openInView":false,"settings":{"hibernate.jdbc.batch_size":"20"},
                 "entities":[{"name":"Owner","className":"o.Owner","table":"owners","idGeneration":"IDENTITY",
                              "sequence":null,"allocationSize":0,"batchSize":0}],
                 "associations":[{"entity":"Owner","attribute":"pets","kind":"ONE_TO_MANY","fetch":"EAGER",
                                  "targetTable":"pets","joinTable":null,"batchSize":0}]}""";
        for (String[] report : new String[][] {{"2026-11-01T10:00:00Z", older}, {"2026-11-01T11:00:00Z", newer}}) {
            adminJdbc.update("INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, collector_version,"
                    + " entity_count, report) VALUES (?, ?::timestamptz, now(), 'petclinic', '0.1.0', 0, ?::jsonb)",
                    projectId, report[0], report[1]);
        }

        assertThat(readModelAsOwner().latestMappings(projectId)).containsOnlyKeys("petclinic")
                .hasEntrySatisfying("petclinic", r -> assertThat(r.ormVersion()).isEqualTo("Hibernate 6.6.53.Final"));
        service.analyze(projectId).orElseThrow();

        List<Problem> eager = readModelAsOwner().problems(projectId, null, "EAGER_FETCH", null);
        assertThat(eager).singleElement().satisfies(p -> {
            // the subject is part of problem_key only; the read model shows it as the association fact
            assertThat(p.generic().facts()).anySatisfy(f -> {
                assertThat(f.name()).isEqualTo("association");
                assertThat(f.value()).isEqualTo("Owner.pets");
            });
            assertThat(p.statementSql()).contains("from pets");
        });
        assertThat(readModelAsOwner().problems(projectId, null, "OPEN_SESSION_IN_VIEW", null)).isEmpty();
        assertThat(readModelAsOwner().latestMappings(projectId + 1000)).isEmpty();
    }

    /** ADR 0105: neither batch fetching nor JOIN FETCH reaches over the end of a transaction. */
    @Test
    void rowsReadInTransactionsOfTheirOwnAreReadBeforeTheLoop() {
        long projectId = fixtures.project("petclinic");
        fixtures.batch(projectId, SpikeBatches.inOwnTransactions(
                SpikeBatches.petsById(SpikeBatches.start(), "req-pets", 12)));
        service.analyze(projectId).orElseThrow();

        assertThat(readModelAsOwner().recommendations(projectId, null, Recommendation.N_PLUS_ONE_FIX, null))
                .singleElement().satisfies(r -> {
                    assertThat(r.summary()).contains("each time in its own transaction");
                    assertThat(r.ormChanges()).extracting(OrmChange::type)
                            .containsExactly(OrmChange.FIND_ALL_BY_ID);
                });
    }

    /** DEF-83: with Open Session in View one session lives through all transactions of a request, so batches work. */
    @Test
    void openSessionInViewKeepsBatchFetchingAcrossTransactions() {
        long projectId = fixtures.project("petclinic");
        fixtures.batch(projectId, SpikeBatches.inOwnTransactions(
                SpikeBatches.ownerList(SpikeBatches.start(), "req-owners", 12)));
        adminJdbc.update("INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, collector_version,"
                + " entity_count, report) VALUES (?, now(), now(), 'petclinic', '0.13.0', 0, ?::jsonb)", projectId, """
                {"protocolVersion":1,"appName":"petclinic","collectorVersion":"0.13.0","sentAtEpochMillis":0,
                 "ormVersion":null,"openInView":true,"settings":{},"entities":[],"associations":[]}""");
        service.analyze(projectId).orElseThrow();

        assertThat(readModelAsOwner().recommendations(projectId, null, Recommendation.N_PLUS_ONE_FIX, null))
                .singleElement().satisfies(r -> {
                    assertThat(r.summary()).doesNotContain("own transaction");
                    assertThat(r.ormChanges()).extracting(OrmChange::type).contains(OrmChange.BATCH_SIZE);
                });
    }

    /** DEF-84: the replay of the GROUP BY query reads the ids with the parent statement. */
    @Test
    void valuesCountedInTransactionsOfTheirOwnKeepTheParentStatement() {
        long projectId = fixtures.project("petclinic");
        fixtures.batch(projectId, SpikeBatches.inOwnTransactions(
                SpikeBatches.visitCounts(SpikeBatches.start(), "req-counts", 12)));
        service.analyze(projectId).orElseThrow();

        assertThat(readModelAsOwner().recommendations(projectId, null, Recommendation.N_PLUS_ONE_FIX, null))
                .singleElement().satisfies(r -> {
                    assertThat(r.ormChanges()).extracting(OrmChange::type).containsExactly(OrmChange.GROUP_BY_QUERY);
                    assertThat(r.parentSql()).contains("from pets");
                });
    }

    /** ADR 0105: Hibernate loads the side of a one-to-one that has no key one by one, whatever @BatchSize says. */
    @Test
    void aOneToOneOfTheMappingReportIsNotBatched() {
        long projectId = storeSpike();
        adminJdbc.update("INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, collector_version,"
                + " entity_count, report) VALUES (?, now(), now(), 'petclinic', '0.13.0', 0, ?::jsonb)", projectId, """
                {"protocolVersion":1,"appName":"petclinic","collectorVersion":"0.13.0","sentAtEpochMillis":0,
                 "ormVersion":null,"openInView":false,"settings":{},
                 "entities":[{"name":"Pet","className":"o.Pet","table":"pets","idGeneration":"IDENTITY",
                              "sequence":null,"allocationSize":0,"batchSize":0}],
                 "associations":[{"entity":"Pet","attribute":"visit","kind":"ONE_TO_ONE","fetch":"EAGER",
                                  "targetTable":"visits","joinTable":null,"batchSize":0,"mappedBy":"pet",
                                  "declaredFetch":"LAZY","keyColumn":"pet_id"}]}""");
        service.analyze(projectId).orElseThrow();

        assertThat(readModelAsOwner().recommendations(projectId, null, Recommendation.N_PLUS_ONE_FIX, null))
                .anySatisfy(r -> {
                    assertThat(r.summary()).contains("load Pet.visit in the query that reads Pet");
                    assertThat(r.ormChanges()).extracting(OrmChange::type)
                            .containsExactly(OrmChange.JOIN_FETCH, OrmChange.ENTITY_GRAPH);
                });
    }

    /** DEF-66: an older collector reports an application without a name as "unknown", its statements as "application". */
    @Test
    void theReportOfAnApplicationWithoutANameBelongsToItsStatements() {
        long unnamed = fixtures.project("unnamed");
        long named = fixtures.project("named");
        for (String[] sender : new String[][] {{"application", "req-a"}, {"unknown", "req-u"}}) {
            long project = sender[0].equals("application") ? unnamed : named;
            fixtures.batch(project, SpikeBatches.ofService(sender[0],
                    SpikeBatches.ownerList(SpikeBatches.start(), sender[1], 1)));
            adminJdbc.update("INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, collector_version,"
                    + " entity_count, report) VALUES (?, now(), now(), 'unknown', '0.1.0', 0, ?::jsonb)", project, """
                    {"protocolVersion":1,"appName":"unknown","collectorVersion":"0.1.0","sentAtEpochMillis":0,
                     "ormVersion":null,"openInView":true,"settings":{},"entities":[],"associations":[]}""");
        }

        assertThat(readModelAsOwner().latestMappings(unnamed)).containsOnlyKeys("application");
        assertThat(readModelAsOwner().latestMappings(named)).containsOnlyKeys("unknown");
        service.analyze(unnamed).orElseThrow();
        assertThat(readModelAsOwner().problems(unnamed, null, "OPEN_SESSION_IN_VIEW", null)).hasSize(1);
    }

    @Test
    void everyServiceOfAProjectIsCheckedWithItsOwnReportAndStatements() {
        // ADR 0098: both services send GET /owners; Open Session in View is on in petclinic only, visits starts last
        long projectId = storeSpike();
        fixtures.batch(projectId, SpikeBatches.ofService("visits",
                SpikeBatches.ownerList(SpikeBatches.start(), "req-visits", 1)));
        for (String[] service : new String[][] {{"petclinic", "10:00", "true"}, {"visits", "11:00", "false"},
                {"without-statements", "12:00", "true"}}) {
            adminJdbc.update("INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, collector_version,"
                    + " entity_count, report) VALUES (?, ?::timestamptz, now(), ?, '0.1.0', 0, ?::jsonb)",
                    projectId, "2026-11-01T" + service[1] + ":00Z", service[0], """
                    {"protocolVersion":1,"appName":"%s","collectorVersion":"0.1.0","sentAtEpochMillis":0,
                     "ormVersion":null,"openInView":%s,"settings":{},"entities":[],"associations":[]}"""
                            .formatted(service[0], service[2]));
        }

        service.analyze(projectId).orElseThrow();

        assertThat(readModelAsOwner().services(projectId)).containsExactly("petclinic", "visits");
        assertThat(readModelAsOwner().problems(projectId, null, "OPEN_SESSION_IN_VIEW", null)).singleElement()
                .satisfies(p -> assertThat(p.generic().facts().getFirst())
                        .isEqualTo(new Problem.Fact("service", "Service", "petclinic", null)));
        assertThat(adminJdbc.queryForObject("SELECT subject FROM v_problem_list WHERE project_id = ?"
                + " AND type = 'OPEN_SESSION_IN_VIEW'", String.class, projectId)).isEqualTo("petclinic");
        List<AnalysisRepository.FingerprintGroup> all = readModelAsOwner()
                .fingerprintGroups(projectId, AnalysisWindow.ALL);
        var byService = readModelAsOwner().fingerprintGroupsByService(projectId, AnalysisWindow.ALL);
        assertThat(byService).containsOnlyKeys("petclinic", "visits");
        assertThat(byService.values().stream().flatMap(List::stream)
                .mapToLong(AnalysisRepository.FingerprintGroup::calls).sum())
                .isEqualTo(all.stream().mapToLong(AnalysisRepository.FingerprintGroup::calls).sum());
    }

    @Test
    void everyAnalysisMeasuresTheTraceOfEachProblemOnItsEndpoint() {
        // ADR 0065: one row per problem with an endpoint and run; the statement ran on the endpoint, so executions > 0
        long projectId = storeSpike();
        long run1 = service.analyze(projectId).orElseThrow().id();
        long run2 = service.analyze(projectId).orElseThrow().id();

        long withEndpoint = adminJdbc.queryForObject(
                "SELECT count(*) FROM problem WHERE project_id = ? AND endpoint_id IS NOT NULL", Long.class, projectId);
        assertThat(withEndpoint).isPositive();
        for (long run : new long[] {run1, run2}) {
            assertThat(adminJdbc.queryForObject(
                    "SELECT count(*) FROM problem_trace_measure WHERE analysis_run_id = ?", Long.class, run))
                    .isEqualTo(withEndpoint);
        }
        long chatty = readModelAsOwner().problems(projectId, null, "CHATTY_REQUEST", null).getFirst().id();
        assertThat(adminJdbc.queryForList("""
                SELECT requests, executions, endpoint_statements, max_batch_size FROM problem_trace_measure
                WHERE problem_id = ? ORDER BY analysis_run_id""", chatty))
                .hasSize(2)
                .allSatisfy(m -> {
                    assertThat((Long) m.get("requests")).isPositive();
                    assertThat((Long) m.get("executions")).isPositive();
                    assertThat((Long) m.get("endpoint_statements")).isGreaterThanOrEqualTo((Long) m.get("executions"));
                    assertThat((Integer) m.get("max_batch_size")).isPositive();
                });
    }

    @Test
    void aRerunKeepsTheProblemAndAddsOneDetectionWithItsOwnFacts() {
        long projectId = storeSpike();
        service.analyze(projectId).orElseThrow();
        long first = readModelAsOwner().problems(projectId, null, "CHATTY_REQUEST", null).getFirst().id();
        service.analyze(projectId).orElseThrow();

        List<Problem> chatty = readModelAsOwner().problems(projectId, null, "CHATTY_REQUEST", null);
        assertThat(chatty).extracting(Problem::id).containsExactly(first);
        assertThat(adminJdbc.queryForObject("SELECT count(DISTINCT analysis_run_id) FROM problem_fact"
                + " WHERE problem_id = ?", Integer.class, first)).isEqualTo(2);
    }
}
