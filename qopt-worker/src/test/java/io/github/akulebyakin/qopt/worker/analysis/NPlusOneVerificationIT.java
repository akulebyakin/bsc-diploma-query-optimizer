package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.verification.VerificationWorker;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;

/**
 * T1 end to end on PostgreSQL 18 (ADR 0035): the PetClinic N+1 of the owner list (one {@code visits} statement per
 * pet, interleaved with one {@code pets} statement per owner, as recorded on the pinned PetClinic and as in run D1 of
 * the manual test with batch fetching off) is detected by the worker's own analysis, which writes the N+1 fix; the
 * verification job then replays that fix on a copy of the same database: the recorded parent statement, one child
 * statement per pet id before, batch statements of {@code = any (?)} after. Needs Docker.
 */
class NPlusOneVerificationIT extends AbstractWorkerIT {

    static final Path COPIES;

    static {
        try {
            COPIES = Files.createTempDirectory("qopt-n-plus-one-copies");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static final String ANALYSIS_URL = createDatabase("petclinic_n1", "/petclinic/schema.sql",
            "/petclinic/scale-data.sql");

    @DynamicPropertySource
    static void worker(DynamicPropertyRegistry registry) {
        registry.add("qopt.analysis.jdbc-url", () -> ANALYSIS_URL);
        registry.add("qopt.analysis.username", AbstractWorkerIT::databaseUser);
        registry.add("qopt.analysis.password", AbstractWorkerIT::databasePassword);
        registry.add("qopt.snapshots.dir", COPIES::toString);
        registry.add("qopt.verification.worker.enabled", () -> "true");
        registry.add("qopt.verification.worker.poll-interval", () -> "1h");
    }

    @BeforeAll
    static void copyOfTheApplicationDatabase() {
        customFormatDump("petclinic_n1", COPIES.resolve("petclinic.dump"));
    }

    @Autowired
    AnalysisService analysis;

    @Autowired
    VerificationWorker worker;

    record Verification(long id, long recommendation) {
    }

    /** The spike's owner list requests stored as ingest stores them, the worker's analysis, a queued job. */
    private Verification detectAndQueue(String latencyMs) {
        long project = fixtures.project("petclinic");
        SpikeBatches s = SpikeBatches.start();
        fixtures.batch(project, SpikeBatches.ownerList(s, "req-abc", 3, 3, 3, 3, 2));
        fixtures.batch(project, SpikeBatches.ownerList(s, "req-page3", 4, 4, 3, 3, 3));
        analysis.analyze(project).orElseThrow();
        List<Recommendation> fixes = readModelAsOwner().recommendations(project, null, Recommendation.N_PLUS_ONE_FIX,
                null);
        assertThat(fixes).singleElement().satisfies(f -> {
            assertThat(f.parentSql()).isEqualTo(Rows.PETS_SQL);
            assertThat(f.batchSize()).isEqualTo(32);
        });
        long recommendation = fixes.getFirst().id();
        long verification = fixtures.queueVerification(project, recommendation,
                fixtures.snapshot(project, "petclinic.dump"));
        adminJdbc.update("UPDATE verification_run SET latency_ms = ?::numeric WHERE id = ?", latencyMs, verification);
        return new Verification(verification, recommendation);
    }

    @Test
    void theDetectedPetClinicNPlusOneIsReplayedFromItsStoredFixToAVerdict() throws Exception {
        Verification v = detectAndQueue("0.200");

        assertThat(worker.run(v.id())).contains(VerificationStatus.DONE);

        Map<String, Object> run = jdbc.queryForMap("""
                SELECT status, failure_reason, batch_form, latency_ms, evidence::text AS evidence
                FROM verification_run WHERE id = ?""", v.id());
        assertThat(run).containsEntry("status", "DONE").containsEntry("batch_form", "ANY_ARRAY");
        assertThat(run.get("latency_ms").toString()).isEqualTo("0.200");
        JsonNode evidence = json.readTree((String) run.get("evidence"));
        assertThat(evidence.path("kind").asText()).isEqualTo("N_PLUS_ONE");
        // the latency of the request was applied, and the form and size of the batches are recorded
        assertThat(evidence.path("measurement").path("latencyPerStatementNanos").asLong()).isEqualTo(200_000L);
        JsonNode n = evidence.path("nPlusOne");
        assertThat(n.path("batchForm").asText()).isEqualTo("ANY_ARRAY");
        assertThat(n.path("batchSize").asInt()).isEqualTo(32);
        assertThat(n.path("latencyPerStatementNanos").asLong()).isEqualTo(200_000L);
        // 10 recorded pets statements, all with one integer parameter
        assertThat(n.path("parentStatement").path("executions").asLong()).isEqualTo(10);
        assertThat(n.path("parentStatement").path("recordedExecutions").asLong()).isEqualTo(10);
        // per replayed request (one owner): one pets statement and one visits statement per pet before, one pets
        // statement and one batch after (2-4 pets per owner, fewer than 32)
        double before = n.path("statementsPerRequest").path("before").asDouble();
        double after = n.path("statementsPerRequest").path("after").asDouble();
        assertThat(before).isGreaterThanOrEqualTo(3.0).isLessThanOrEqualTo(5.0);
        assertThat(after).isEqualTo(2.0);
        // both variants read the same pet ids (pets.id, not types.id) and the same rows
        assertThat(evidence.path("beforeWorkload").path("keysDigest").asText())
                .isEqualTo(evidence.path("afterWorkload").path("keysDigest").asText());
        assertThat(evidence.path("beforeWorkload").path("rows").asLong())
                .isEqualTo(evidence.path("afterWorkload").path("rows").asLong());
        assertThat(evidence.path("notes").toString())
                .contains("child id read from parent column pets.id (foreign key visits.pet_id in the copy)");
        assertThat(evidence.path("change").asText()).contains("= any (?)").contains("at most 32 ids per statement");
        assertThat(evidence.path("afterPlans").get(1).path("label").asText()).isEqualTo("batch");
        // every query of the request with its time (ADR 0108)
        assertThat(evidence.path("beforeQueries").get(1).path("label").asText()).isEqualTo("child");
        assertThat(evidence.path("beforeQueries").get(1).path("statements").asInt())
                .isEqualTo(evidence.path("beforeWorkload").path("childStatements").asInt());
        assertThat(evidence.path("afterQueries").get(1).path("label").asText()).isEqualTo("batch");
        assertThat(evidence.path("afterQueries").get(1).path("nanos").asLong()).isPositive();

        // ADR 0026: the stored scenario is a valid document of qopt-scenario that describes this replay
        io.github.akulebyakin.qopt.scenario.Scenario scenario = io.github.akulebyakin.qopt.scenario.ScenarioReader
                .read(evidence.path("scenario").toString());
        assertThat(scenario.kind()).isEqualTo("N_PLUS_ONE_FIX");
        assertThat(scenario.snapshotFile()).isEqualTo("petclinic.dump");
        assertThat(scenario.nPlusOne().batchSize()).isEqualTo(32);
        assertThat(scenario.nPlusOne().childSql()).isEqualTo(Rows.VISITS_SQL);
        assertThat(scenario.measurement().latencyPerStatementNanos()).isEqualTo(200_000L);
        assertThat(scenario.measurement().measuredRuns()).isEqualTo(10);

        // the verdict comes from qopt-verdict; this test does not presume its value
        assertThat(jdbc.queryForObject("SELECT verdict FROM verification_verdict WHERE verification_run_id = ?",
                String.class, v.id())).isIn("IMPROVES", "INCONCLUSIVE", "NEUTRAL", "DEGRADES");
        assertThat(jdbc.queryForObject("SELECT status FROM recommendation WHERE id = ?", String.class,
                v.recommendation())).isEqualTo("VERIFIED");
        // statements per measured run: repetitions x requests x statements per request on each variant
        int repetitions = evidence.path("repetitionsPerRun").asInt();
        int requests = n.path("replayedRequests").asInt();
        assertThat(jdbc.queryForList("""
                SELECT DISTINCT statement_count FROM verification_measurement
                WHERE verification_run_id = ? AND variant = 'AFTER' AND NOT is_warmup""", Integer.class, v.id()))
                .containsExactly(repetitions * requests * 2);
    }

    /** Rows loaded by their own id have no association to fetch: one query for all ids, and it can be verified. */
    @Test
    void rowsLoadedByIdInALoopAreReadWithOneQuery() throws Exception {
        long project = fixtures.project("petclinic");
        SpikeBatches s = SpikeBatches.start();
        fixtures.batch(project, SpikeBatches.petsById(s, "req-1", 12));
        fixtures.batch(project, SpikeBatches.petsById(s, "req-2", 12));
        analysis.analyze(project).orElseThrow();
        List<Recommendation> fixes = readModelAsOwner().recommendations(project, null, Recommendation.N_PLUS_ONE_FIX,
                null);
        assertThat(fixes).singleElement().satisfies(f -> {
            assertThat(f.summary()).startsWith("pets is loaded by id up to 12 times per request")
                    .contains("findAllById(ids)").doesNotContain("JOIN FETCH", "@BatchSize");
            assertThat(f.ormChanges()).singleElement().satisfies(c -> assertThat(c.type()).isEqualTo("FIND_ALL_BY_ID"));
            assertThat(f.parentSql()).isNull();
            assertThat(f.batchSize()).isNull();
        });
        long verification = fixtures.queueVerification(project, fixes.getFirst().id(),
                fixtures.snapshot(project, "petclinic.dump"));

        assertThat(worker.run(verification)).contains(VerificationStatus.DONE);

        JsonNode evidence = json.readTree(jdbc.queryForObject(
                "SELECT evidence::text FROM verification_run WHERE id = ?", String.class, verification));
        JsonNode n = evidence.path("nPlusOne").path("statementsPerRequest");
        // the read of the ids and 12 statements before, the read and one statement after
        assertThat(n.path("before").asDouble()).isBetween(2.0, 13.0);
        assertThat(n.path("after").asDouble()).isEqualTo(2.0);
        assertThat(evidence.path("beforeWorkload").path("rows").asLong()).isPositive()
                .isEqualTo(evidence.path("afterWorkload").path("rows").asLong());
    }
}
