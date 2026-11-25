package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.platform.testsupport.FormSignIn;
import tools.jackson.databind.JsonNode;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The platform's retired surfaces over the analysis (kept until step B11): the admin JSON API of
 * {@link AnalysisController} and the Problems pages, on spike-shaped events ingested through the platform's own ingest
 * endpoint. The analysis itself moved to {@code qopt-worker}, where {@code PetClinicAnalysisIT} checks it in detail.
 * The analysis database is a second database in the same container with the PetClinic tables and seeded scaled data
 * (20,000 owners). Needs Docker.
 */
class AnalysisPagesIT extends AbstractPostgresIT {

    static final String ANALYSIS_URL = createDatabase("petclinic_copy",
            "/petclinic/schema.sql", "/petclinic/scale-data.sql");

    @DynamicPropertySource
    static void analysisDatabase(DynamicPropertyRegistry registry) {
        registry.add("qopt.analysis.jdbc-url", () -> ANALYSIS_URL);
        registry.add("qopt.analysis.username", AbstractPostgresIT::databaseUser);
        registry.add("qopt.analysis.password", AbstractPostgresIT::databasePassword);
    }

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
    void adminApiAnalysesListsAndAnswers404ForUnknownProjects() throws Exception {
        long projectId = ingestSpike();
        String base = "/api/v1/projects/" + projectId;
        admin(post(base + "/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullScanStatus").value("DONE"))
                .andExpect(jsonPath("$.nPlusOneProblems").value(1))
                .andExpect(jsonPath("$.fullScanProblems").value(2))
                .andExpect(jsonPath("$.recommendations").value(3));
        admin(get(base + "/analysis")).andExpect(status().isOk()).andExpect(jsonPath("$.fullScanProblems").value(2));

        JsonNode nPlusOne = body(admin(get(base + "/problems").param("type", "N_PLUS_ONE")).andExpect(status().isOk()));
        assertThat(nPlusOne).hasSize(1);
        assertThat(nPlusOne.get(0).at("/nPlusOne/repeatMax").asInt()).isEqualTo(17);
        admin(get(base + "/problems").param("type", "full_scan")).andExpect(jsonPath("$", hasSize(2)));
        admin(get(base + "/problems").param("endpoint", "GET /owners/{ownerId}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
        admin(get(base + "/problems").param("endpoint", "GET /owners").param("status", "open"))
                .andExpect(jsonPath("$", hasSize(3)));
        admin(get(base + "/problems").param("type", "LOCKING")).andExpect(status().isBadRequest());
        admin(get(base + "/recommendations").param("kind", "CREATE_INDEX")).andExpect(jsonPath("$", hasSize(2)));
        admin(get(base + "/recommendations").param("kind", "N_PLUS_ONE_FIX")
                .param("problemId", nPlusOne.get(0).get("id").asString()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].batchSize").value(32));

        admin(post("/api/v1/projects/999/analysis")).andExpect(status().isNotFound());
        admin(get("/api/v1/projects/999/problems")).andExpect(status().isNotFound());
        admin(get("/api/v1/projects/999/recommendations")).andExpect(status().isNotFound());
        // admin chain: CSRF stays on for the POST
        mvc.perform(post(base + "/analysis").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("select"));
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
                "are the same repeated query", "Repeated query (<span>17</span>)", SpikeBatches.VISITS_SQL,
                "Not tested");
        // an administrator without the developer role does not see "Verify" (UX specification 3.3)
        assertThat(details).doesNotContain("/verify\"");
    }
}
