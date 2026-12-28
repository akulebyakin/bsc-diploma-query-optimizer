package io.github.akulebyakin.qopt.api.suggestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisProperties;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRun;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Cross-service contract of an N+1 suggestion (defect E2E-1 of the PetClinic end-to-end test, ADR 0033): the
 * statements of one PetClinic request are stored as qopt-ingest stores them, qopt-worker's own analysis code
 * ({@link AnalysisService}, connected as {@code qopt_worker}) detects the N+1 and writes its suggestion, and this service
 * must then answer the problem, the suggestion and its verification options with 200, show a change and a diff made of
 * code, and start a verification. Before the fix the worker wrote {@code orm_changes} as {@code {kind, text}} and every
 * one of these operations answered 500; the other tests did not see it because their fixtures write the documented
 * format in SQL. Needs Docker.
 */
class WorkerWrittenNPlusOneIT extends AbstractApiIT {

    static final String PETS_SQL = "select p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,p1_0.type_id"
            + " from pets p1_0 where p1_0.owner_id=?";
    static final String VISITS_SQL = "select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description"
            + " from visits v1_0 where v1_0.pet_id=? order by v1_0.visit_date";
    static final int REPEATS = 17;

    static final ProblemFixtures FIXTURES = new ProblemFixtures();
    static final JsonMapper JSON = JsonMapper.builder().build();

    static long userId;
    static Project project;
    static long problemId;
    static long suggestionId;

    @BeforeAll
    static void workerAnalysesOnePetClinicRequest() {
        userId = FIXTURES.user("Nora Developer", "DEVELOPER");
        project = FIXTURES.project("SKIPPED");
        storeRequest(project);

        AnalysisRepository repository = new AnalysisRepository(new JdbcTemplate(ApiDatabase.workerDataSource()),
                new DataSourceTransactionManager(ApiDatabase.workerDataSource()), JsonMapper.builder().build());
        AnalysisService analysis = new AnalysisService(repository, new NoAnalysisDatabase(),
                new AnalysisProperties(null, null, null, 10, 10_000, Duration.ofSeconds(10), Duration.ofSeconds(60),
                        1000, Duration.ofHours(24)), Clock.systemUTC());
        Optional<AnalysisRun> run = analysis.analyze(project.id());
        assertThat(run).hasValueSatisfying(r -> assertThat(r.nPlusOneProblems()).isEqualTo(1));

        JdbcTemplate admin = ApiDatabase.adminJdbc();
        problemId = admin.queryForObject("SELECT id FROM problem WHERE project_id = ? AND type = 'N_PLUS_ONE'",
                Long.class, project.id());
        suggestionId = admin.queryForObject("SELECT id FROM recommendation WHERE problem_id = ?", Long.class,
                problemId);
        // the worker's format reached the database: no element with the fields of the old format
        assertThat(admin.queryForObject("SELECT orm_changes::text FROM orm_fix_recommendation"
                + " WHERE recommendation_id = ?", String.class, suggestionId))
                .contains("\"type\"", "\"target\"", "\"snippet\"").doesNotContain("\"kind\"", "\"text\"");
    }

    /**
     * One request of {@code GET /owners} in PetClinic as qopt-ingest stores it: the pets of an owner, then the visits
     * of each pet, all from the same place in code.
     */
    static void storeRequest(Project project) {
        JdbcTemplate db = ApiDatabase.adminJdbc();
        long batch = db.queryForObject("""
                INSERT INTO ingest_batch (project_id, sent_at, protocol_version, app_name, collector_version,
                                          dropped_events, statement_count)
                VALUES (?, now(), 1, 'petclinic', '0.1.0', 0, ?) RETURNING id""", Long.class, project.id(),
                1 + REPEATS);
        Instant start = Instant.now().minusSeconds(60);
        statement(db, project, batch, PETS_SQL, start);
        for (int i = 1; i <= REPEATS; i++) {
            statement(db, project, batch, VISITS_SQL, start.plusMillis(i));
        }
    }

    private static void statement(JdbcTemplate db, Project project, long batch, String sql, Instant at) {
        db.update("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql) VALUES (?, ?, ?)
                ON CONFLICT (project_id, fingerprint) DO NOTHING""", project.id(), StatementFingerprint.of(sql),
                StatementFingerprint.normalize(sql));
        db.update("""
                INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                SELECT ?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), ?, id
                FROM query_fingerprint WHERE project_id = ? AND fingerprint = ?
                ON CONFLICT (project_id, sql_sha256) DO NOTHING""", project.id(), sql, sql, project.id(),
                StatementFingerprint.of(sql));
        db.update("""
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id,
                                             request_id, started_at, duration_ns, params, batch_size, success)
                SELECT ?, ?, t.id, ?, ?, 'req-e2e-1', ?, 250000, '[{"index":1,"type":"INTEGER"}]'::jsonb, 1, true
                FROM statement_text t WHERE t.project_id = ? AND t.sql_sha256 = encode(sha256(convert_to(?, 'UTF8')),
                     'hex')""", project.id(), batch, project.endpointId(), project.locationId(),
                java.sql.Timestamp.from(at), project.id(), sql);
    }

    static RequestPostProcessor developer() {
        return SignedIn.as(userId, PlatformRole.DEVELOPER);
    }

    @Test
    void theProblemIsShownWithItsSuggestion() throws Exception {
        mvc.perform(get("/api/v1/problems/{id}", problemId).with(developer()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("N_PLUS_ONE"))
                .andExpect(jsonPath("$.title").value("Same query repeated: visits"))
                .andExpect(jsonPath("$.suggestions[0].id").value(suggestionId))
                .andExpect(jsonPath("$.suggestions[0].kind").value("N_PLUS_ONE_FIX"));
    }

    @Test
    void theSuggestionShowsCodeAsTheChangeAndTheDiff() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/suggestions/{id}", suggestionId).with(developer())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.change").value("@BatchSize(size = 32) on pets -> visits.pet_id"))
                .andExpect(jsonPath("$.diff").value(not(containsString("Annotate"))))
                .andReturn();
        JsonNode body = JSON.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        // every snippet is an added line; then the statement and its IN after-variant
        assertThat(body.get("diff").asText()).startsWith("""
                +@BatchSize(size = 32)
                +spring.jpa.properties.hibernate.default_batch_fetch_size=32
                +left join fetch pets.visits
                -""" + VISITS_SQL + "\n+").contains("where v1_0.pet_id in ({ids})");
        assertThat(body.get("title").asText()).isEqualTo("Load visits in batches");
    }

    @Test
    void verificationOptionsAndStartAnswer() throws Exception {
        MvcResult options = mvc.perform(get("/api/v1/suggestions/{id}/verification-options", suggestionId)
                        .with(developer()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workloads[0].requests").value(17))
                .andReturn();
        String workload = JSON.readTree(options.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("workloads").get(0).get("id").asText();

        mvc.perform(post("/api/v1/suggestions/{id}/verifications", suggestionId)
                        .with(developer()).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(java.util.Map.of("snapshotId", project.snapshotId(),
                                "workloadId", workload, "repetitions", 10))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("QUEUED"));
        // qopt.verification.n-plus-one-latency-ms (0.25 in AbstractApiIT) is stored for the worker to apply (ADR 0035)
        assertThat(ApiDatabase.adminJdbc().queryForObject(
                "SELECT latency_ms::text FROM verification_run WHERE recommendation_id = ?", String.class,
                suggestionId)).isEqualTo("0.250");
    }

    /**
     * Rows stored by the worker before the fix (problem 3 and suggestion 3 of the owner's stack): V19 rewrites
     * {@code {kind, text}} into exactly what the corrected worker writes, and the suggestion can be read again.
     */
    @Test
    void migrationV19RepairsASuggestionInTheOldFormat() throws Exception {
        JdbcTemplate admin = ApiDatabase.adminJdbc();
        String written = ormChanges(admin);
        admin.update("""
                UPDATE orm_fix_recommendation SET orm_changes = '[
                  {"kind": "BATCH_SIZE", "text": "Annotate the collection of visits rows mapped by foreign key
                    visits.pet_id on the entity of table pets with @BatchSize(size = 32)"},
                  {"kind": "DEFAULT_BATCH_FETCH_SIZE", "text": "Or set
                    spring.jpa.properties.hibernate.default_batch_fetch_size=32 to batch all lazy and eager loads"},
                  {"kind": "JOIN_FETCH", "text": "Or load the association with JOIN FETCH (or an entity graph)"}
                ]'::jsonb WHERE recommendation_id = ?""".replace("\n    ", " "), suggestionId);
        mvc.perform(get("/api/v1/suggestions/{id}", suggestionId).with(developer()))
                .andExpect(status().isInternalServerError());

        try (var script = getClass().getResourceAsStream("/db/migration/V19__orm_changes_documented_format.sql")) {
            admin.execute(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }

        assertThat(ormChanges(admin)).isEqualTo(written);
        mvc.perform(get("/api/v1/suggestions/{id}", suggestionId).with(developer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.change").value("@BatchSize(size = 32) on pets -> visits.pet_id"));
    }

    private static String ormChanges(JdbcTemplate admin) {
        return admin.queryForObject("SELECT orm_changes::text FROM orm_fix_recommendation WHERE recommendation_id = ?",
                String.class, suggestionId);
    }

    /** The worker without an analysis copy: full-scan detection is skipped, the N+1 analysis runs on SQL only. */
    static final class NoAnalysisDatabase implements AnalysisDatabase {

        @Override
        public boolean configured() {
            return false;
        }

        @Override
        public Session open() {
            throw new UnsupportedOperationException("no analysis database in this test");
        }
    }
}
