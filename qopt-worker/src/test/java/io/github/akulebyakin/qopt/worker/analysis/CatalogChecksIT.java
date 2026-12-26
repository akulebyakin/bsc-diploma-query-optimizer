package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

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
            "/petclinic/schema.sql", "/petclinic/scale-data.sql");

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

        assertThat(readModelAsOwner().latestMapping(projectId)).hasValueSatisfying(r ->
                assertThat(r.ormVersion()).isEqualTo("Hibernate 6.6.53.Final"));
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
        assertThat(readModelAsOwner().latestMapping(projectId + 1000)).isEmpty();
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
