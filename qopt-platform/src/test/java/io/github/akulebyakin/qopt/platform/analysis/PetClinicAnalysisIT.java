package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.platform.testsupport.FormSignIn;
import tools.jackson.databind.JsonNode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Steps 7 and 8 end to end on PostgreSQL 18.0: spike-shaped statement events are ingested; the analysis database is a
 * second database in the same container with the PetClinic tables and seeded scaled data (20,000 owners), standing in
 * for a copy restored from a snapshot. Needs Docker.
 */
@ExtendWith(OutputCaptureExtension.class)
class PetClinicAnalysisIT extends AbstractPostgresIT {

    static final String ANALYSIS_URL = createDatabase("petclinic_copy",
            "/petclinic/schema.sql", "/petclinic/scale-data.sql");

    @DynamicPropertySource
    static void analysisDatabase(DynamicPropertyRegistry registry) {
        registry.add("qopt.analysis.jdbc-url", () -> ANALYSIS_URL);
        registry.add("qopt.analysis.username", AbstractPostgresIT::databaseUser);
        registry.add("qopt.analysis.password", AbstractPostgresIT::databasePassword);
    }

    static final String INDEX_DDL = "CREATE INDEX \"qopt_owners_last_name_pattern_idx\" ON \"public\".\"owners\""
            + " (\"last_name\" text_pattern_ops)";

    private long ingestSpike() throws Exception {
        String token = registerProject("petclinic");
        SpikeBatches s = SpikeBatches.start();
        ingest(token, SpikeBatches.ownerList(s, "req-abc", 3, 3, 3, 3, 2)).andExpect(status().isAccepted());
        ingest(token, SpikeBatches.ownerList(s, "req-page3", 4, 4, 3, 3, 3)).andExpect(status().isAccepted());
        ingest(token, SpikeBatches.ownerPage(s, "req-owner")).andExpect(status().isAccepted());
        ingest(token, SpikeBatches.outsideRequest(s)).andExpect(status().isAccepted());
        return jdbc.queryForObject("SELECT id FROM project WHERE name = 'petclinic'", Long.class);
    }

    private ResultActions admin(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.perform(request.with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf()));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    @Test
    void detectsTheSpikeProblemsAndRecommendsFixes(CapturedOutput output) throws Exception {
        long projectId = ingestSpike();
        String base = "/api/v1/projects/" + projectId;

        admin(post(base + "/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statements").value(21 + 24 + 7 + 13))
                .andExpect(jsonPath("$.requests").value(3))
                .andExpect(jsonPath("$.nPlusOneThreshold").value(10))
                .andExpect(jsonPath("$.fullScanStatus").value("DONE"))
                .andExpect(jsonPath("$.fullScanNote").value(nullValue()))
                .andExpect(jsonPath("$.plansExplained").value(5))
                .andExpect(jsonPath("$.plansFailed").value(0))
                .andExpect(jsonPath("$.nPlusOneProblems").value(1))
                .andExpect(jsonPath("$.fullScanProblems").value(2))
                .andExpect(jsonPath("$.recommendations").value(3));

        // US2.1: visits found; pets (5 repeats per page) is the known miss; owner page (6 visits) below threshold
        JsonNode nPlusOne = body(admin(get(base + "/problems").param("type", "N_PLUS_ONE")).andExpect(status().isOk()));
        assertThat(nPlusOne).hasSize(1);
        JsonNode visits = nPlusOne.get(0);
        assertThat(visits.get("statementSql").asString()).isEqualTo(Rows.VISITS_SQL);
        assertThat(visits.get("endpoint").asString()).isEqualTo("GET /owners");
        assertThat(visits.get("status").asString()).isEqualTo("OPEN");
        assertThat(visits.get("calls").asLong()).isEqualTo(31);
        assertThat(visits.at("/nPlusOne/repeatMax").asInt()).isEqualTo(17);
        assertThat(visits.at("/nPlusOne/repeatMedian").asDouble()).isEqualTo(15.5);
        assertThat(visits.at("/nPlusOne/affectedRequests").asInt()).isEqualTo(2);
        assertThat(visits.at("/nPlusOne/parentSql").asString()).isEqualTo(Rows.PETS_SQL);
        assertThat(visits.at("/location/className").asString()).endsWith("OwnerController");
        assertThat(visits.at("/location/methodName").asString()).isEqualTo("processFindForm");
        // 31 x 0.08 ms of 2 x 0.9 + 10 x 0.12 + 31 x 0.08 + 2 x 0.7 = 6.88 ms
        assertThat(visits.get("shareOfEndpointTime").asDouble()).isCloseTo(2.48 / 6.88,
                org.assertj.core.data.Offset.offset(1e-9));

        // US2.2: list and count statements scan owners (20,000 rows > 10,000); other scans use indexes
        JsonNode fullScans = body(admin(get(base + "/problems").param("type", "full_scan")).andExpect(status().isOk()));
        assertThat(fullScans).hasSize(2);
        for (JsonNode p : fullScans) {
            assertThat(p.get("endpoint").asString()).isEqualTo("GET /owners");
            assertThat(p.at("/fullScan/table").asString()).isEqualTo("owners");
            assertThat(p.at("/fullScan/schema").asString()).isEqualTo("public");
            assertThat(p.at("/fullScan/tableRows").asDouble()).isEqualTo(20_000);
            // planned with the prefix literal 'a%' and the backslash for ESCAPE ? (ADR 0005 amendment)
            assertThat(p.at("/fullScan/filter").asString()).isEqualTo("(o1_0.last_name ~~ 'a%'::text)");
        }
        java.util.List<String> scanned = new java.util.ArrayList<>();
        fullScans.forEach(p -> scanned.add(p.get("statementSql").asString()));
        assertThat(scanned).containsExactlyInAnyOrder(Rows.OWNERS_SQL, SpikeBatches.OWNERS_COUNT_SQL);

        // US5.1 filters
        admin(get(base + "/problems").param("endpoint", "GET /owners/{ownerId}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
        admin(get(base + "/problems").param("endpoint", "GET /owners").param("status", "open"))
                .andExpect(jsonPath("$", hasSize(3)));
        admin(get(base + "/problems").param("type", "LOCKING")).andExpect(status().isBadRequest());

        // US3.1: text_pattern_ops, because the plain btree owners_last_name_idx already exists
        JsonNode indexes = body(admin(get(base + "/recommendations").param("kind", "CREATE_INDEX"))
                .andExpect(status().isOk()));
        assertThat(indexes).hasSize(2);
        for (JsonNode r : indexes) {
            assertThat(r.get("status").asString()).isEqualTo("UNVERIFIED");
            assertThat(r.get("indexDdl").asString()).isEqualTo(INDEX_DDL);
        }

        // US3.2: @BatchSize on the association behind visits.pet_id, IN (...) after-variant, nothing to index
        JsonNode fixes = body(admin(get(base + "/recommendations").param("kind", "N_PLUS_ONE_FIX")
                .param("problemId", visits.get("id").asString())).andExpect(status().isOk()));
        assertThat(fixes).hasSize(1);
        JsonNode fix = fixes.get(0);
        assertThat(fix.get("status").asString()).isEqualTo("UNVERIFIED");
        assertThat(fix.get("childTable").asString()).isEqualTo("visits");
        assertThat(fix.get("fkColumn").asString()).isEqualTo("pet_id");
        assertThat(fix.get("parentTable").asString()).isEqualTo("pets");
        assertThat(fix.get("association").asString()).isEqualTo("pets -> visits.pet_id");
        assertThat(fix.get("batchSize").asInt()).isEqualTo(32);
        assertThat(fix.get("beforeSql").asString()).isEqualTo(Rows.VISITS_SQL);
        assertThat(fix.get("parentSql").asString()).isEqualTo(Rows.PETS_SQL);
        assertThat(fix.get("afterSqlTemplate").asString()).contains("where v1_0.pet_id in ({ids}) order by");
        assertThat(fix.get("afterSqlNote").isNull()).isTrue();
        assertThat(fix.get("indexDdl").isNull()).isTrue(); // visits_pet_id_idx exists
        assertThat(fix.at("/ormChanges/0/kind").asString()).isEqualTo("BATCH_SIZE");
        assertThat(fix.at("/ormChanges/0/text").asString()).contains("@BatchSize(size = 32)").contains("visits.pet_id");
        assertThat(fix.get("summary").asString()).contains("OwnerController.processFindForm():112");

        admin(get(base + "/analysis")).andExpect(status().isOk()).andExpect(jsonPath("$.fullScanProblems").value(2));

        // analysis logs carry counts only
        assertThat(output.getAll()).contains("Analysis done: project=" + projectId);
        assertThat(output.getAll().lines().filter(line -> line.contains(".analysis."))).isNotEmpty()
                .allSatisfy(line -> assertThat(line).doesNotContain("from visits").doesNotContain("from owners"));
    }

    /**
     * US5.1 acceptance on the Problems page (SCR-05, issue #60): the filter "GET /owners" shows only that endpoint's
     * problems with type, calls, share of time and place in code; another endpoint shows E-04.
     */
    @Test
    void problemsPageFiltersByEndpoint() throws Exception {
        long projectId = ingestSpike();
        admin(post("/api/v1/projects/" + projectId + "/analysis")).andExpect(status().isOk());
        var session = FormSignIn.session(mvc, ADMIN_USER, ADMIN_PASSWORD);
        String base = "/projects/" + projectId + "/problems";

        String page = mvc.perform(get(base).param("endpoint", "GET /owners").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page.split("class=\"problem-row", -1)).hasSize(4);
        assertThat(page).contains("Repeated queries on visits", "17 repeated queries per request", "Full scan of owners",
                "about 20,000 rows read", "OwnerController.processFindForm()", "<span>N+1</span>",
                "<span>Full table scan</span>", ">31<", ">36%<");
        assertThat(page).doesNotContain("GET /owners/{ownerId}</option>\n");

        mvc.perform(get(base).param("endpoint", "GET /owners/{ownerId}").session(session))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("No problems match these filters.")));

        // SCR-06 of the N+1 problem: the request with 17 repeats, its statements in order, and the suggestion
        long visits = jdbc.queryForObject("SELECT id FROM problem WHERE project_id = ? AND type = 'N_PLUS_ONE'",
                Long.class, projectId);
        String details = mvc.perform(get(base + "/" + visits).session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(details).contains("<h1>Repeated queries on visits</h1>", "queries in the request",
                "are the same repeated query", "Repeated query (<span>17</span>)", Rows.VISITS_SQL, "Not tested");
        // an administrator without the developer role does not see "Verify" (UX specification 3.3)
        assertThat(details).doesNotContain("/verify\"");
    }

    @Test
    void fingerprintsAndSqlTextsAreStoredOnceAtIngest() throws Exception {
        ingestSpike();
        assertThat(jdbc.queryForObject("SELECT DISTINCT fingerprint FROM " + AnalysisRepository.STATEMENTS
                + " s WHERE normalized_sql = ?", String.class, Rows.VISITS_SQL)).isEqualTo(Fingerprints.of(Rows.VISITS_SQL));
        assertThat(jdbc.queryForObject("SELECT fingerprint_sql FROM query_fingerprint WHERE fingerprint = ?",
                String.class, Fingerprints.of(Rows.VISITS_SQL))).isEqualTo(Fingerprints.normalize(Rows.VISITS_SQL));
        // 3NF: each distinct SQL text once, however often it was executed
        assertThat(jdbc.queryForObject("SELECT count(*) FROM statement_text WHERE normalized_sql = ?",
                Integer.class, Rows.VISITS_SQL)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM statement_event e JOIN statement_text t ON t.id = e.statement_text_id
                WHERE t.normalized_sql = ?""", Integer.class, Rows.VISITS_SQL)).isGreaterThan(1);
    }

    @Test
    void afterApplyingTheRecommendedIndexTheFullScanIsNoLongerReported() throws Exception {
        long projectId = ingestSpike();
        String base = "/api/v1/projects/" + projectId;
        admin(post(base + "/analysis")).andExpect(status().isOk()).andExpect(jsonPath("$.fullScanProblems").value(2));
        String ddl = jdbc.queryForObject("SELECT DISTINCT index_ddl FROM index_recommendation",
                String.class);
        String explain = "EXPLAIN (FORMAT JSON) select count(o1_0.id) from owners o1_0"
                + " where o1_0.last_name like 'Abc%' escape '\\'";
        try (Connection c = DriverManager.getConnection(ANALYSIS_URL, databaseUser(), databasePassword());
             Statement s = c.createStatement()) {
            assertThat(plan(s, explain)).contains("\"Seq Scan\"");
            s.execute(ddl);
            try {
                assertThat(plan(s, explain)).doesNotContain("\"Seq Scan\"")
                        .contains("qopt_owners_last_name_pattern_idx");
                admin(post(base + "/analysis")).andExpect(status().isOk())
                        .andExpect(jsonPath("$.fullScanProblems").value(0))
                        .andExpect(jsonPath("$.nPlusOneProblems").value(1));
                admin(get(base + "/problems").param("type", "FULL_SCAN").param("status", "OPEN"))
                        .andExpect(jsonPath("$", hasSize(0)));
                // kept, with their recommendations, for the verification results that refer to them
                admin(get(base + "/problems").param("type", "FULL_SCAN").param("status", "NOT_DETECTED"))
                        .andExpect(jsonPath("$", hasSize(2)));
                // a problem found in run 1 and not in run 2 keeps its detection of run 1 (with evidence); the N+1
                // problem found by both runs has two detections
                assertThat(jdbc.queryForList("""
                        SELECT p.type || ':' || p.status || ':' || count(d.*) || ':' || count(e.*)
                        FROM problem p
                        JOIN problem_detection d ON d.problem_id = p.id
                        LEFT JOIN full_scan_evidence e
                               ON e.problem_id = d.problem_id AND e.analysis_run_id = d.analysis_run_id
                        GROUP BY p.id ORDER BY p.id""", String.class))
                        .containsExactlyInAnyOrder("N_PLUS_ONE:OPEN:2:0", "FULL_SCAN:NOT_DETECTED:1:1",
                                "FULL_SCAN:NOT_DETECTED:1:1");
            } finally {
                s.execute("DROP INDEX qopt_owners_last_name_pattern_idx");
            }
        }
        // detected again without the index: OPEN with the same id
        admin(post(base + "/analysis")).andExpect(status().isOk()).andExpect(jsonPath("$.fullScanProblems").value(2));
        assertThat(count("problem")).isEqualTo(3);
    }

    @Test
    void rerunKeepsProblemAndRecommendationIdsAndUnknownProjectIs404() throws Exception {
        long projectId = ingestSpike();
        String base = "/api/v1/projects/" + projectId;
        admin(post(base + "/analysis")).andExpect(status().isOk());
        java.util.List<Long> problemIds = jdbc.queryForList("SELECT id FROM problem ORDER BY id", Long.class);
        java.util.List<Long> recommendationIds = jdbc.queryForList("SELECT id FROM recommendation ORDER BY id",
                Long.class);
        admin(post(base + "/analysis")).andExpect(status().isOk()).andExpect(jsonPath("$.nPlusOneProblems").value(1));
        assertThat(jdbc.queryForList("SELECT id FROM problem ORDER BY id", Long.class)).isEqualTo(problemIds);
        assertThat(jdbc.queryForList("SELECT id FROM recommendation ORDER BY id", Long.class))
                .isEqualTo(recommendationIds);
        // every problem was detected by both runs: one detection row per problem and run
        assertThat(jdbc.queryForObject("SELECT count(*) FROM problem_detection", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT problem_id) FROM problem_detection"
                + " WHERE analysis_run_id = (SELECT max(id) FROM analysis_run)", Integer.class)).isEqualTo(3);
        assertThat(count("problem")).isEqualTo(3);
        assertThat(count("recommendation")).isEqualTo(3);
        assertThat(count("analysis_run")).isEqualTo(2);
        JsonNode problems = body(admin(get(base + "/problems")));
        assertThat(problems).hasSize(3);
        // ordered by share of endpoint time: visits N+1 (2.48 of 6.88 ms) first
        assertThat(problems.get(0).get("type").asString()).isEqualTo("N_PLUS_ONE");

        admin(post("/api/v1/projects/999/analysis")).andExpect(status().isNotFound());
        admin(get("/api/v1/projects/999/problems")).andExpect(status().isNotFound());
        admin(get("/api/v1/projects/999/recommendations")).andExpect(status().isNotFound());
        // admin chain: CSRF stays on for the POST
        mvc.perform(post(base + "/analysis").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("select"));
    }

    private static String plan(Statement s, String explain) throws Exception {
        try (ResultSet rs = s.executeQuery(explain)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
