package io.github.akulebyakin.qopt.api.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures.Suggestion;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Stored scenario versions (ADR 0042) end to end on PostgreSQL: a version is stored only when the document passes the
 * scenario schema and describes the suggestion's change; versions are numbered per suggestion; the draft is the
 * scenario of the newest finished verification; a verification started from a version takes its runs, seeds and
 * latency, and refuses a version of another suggestion. Needs Docker.
 */
class ScenarioApiIT extends AbstractApiIT {

    static final String DDL = "CREATE INDEX qopt_owners_last_name_idx ON public.owners (last_name)";
    static final String SQL = "select o.id from owners o where o.last_name like ?";

    @Autowired
    JsonMapper json;

    final PlatformFixtures fixtures = new PlatformFixtures();
    final JdbcTemplate admin = ApiDatabase.adminJdbc();
    long developer;
    long snapshot;
    Suggestion suggestion;

    @BeforeEach
    void setUp() {
        developer = fixtures.user("Dana Developer", PlatformRole.DEVELOPER);
        long project = fixtures.project();
        snapshot = fixtures.snapshot(project, developer);
        suggestion = fixtures.suggestion(project);
        fixtures.requests(suggestion, 3, Duration.ofHours(1));
    }

    static Map<String, Object> document(String ddl, int runs) {
        return Map.of("schemaVersion", 1, "snapshot", Map.of("file", "any.dump"),
                "change", Map.of("kind", "CREATE_INDEX", "ddl", ddl,
                        "statements", List.of(Map.of("sql", SQL, "shapes", List.of(Map.of("index", 1,
                                "jdbcType", "VARCHAR", "isNull", false, "length", "UP_TO_8",
                                "leadingWildcard", false, "trailingWildcard", true))))),
                "measurement", Map.of("measuredRuns", runs, "warmupRuns", 2, "orderSeed", 11, "latencyMs", 0.25),
                "synthesis", Map.of("seed", 12));
    }

    MockHttpServletRequestBuilder create(long suggestionId, Object body, PlatformRole role) {
        return post("/api/v1/suggestions/{id}/scenarios", suggestionId)
                .with(SignedIn.as(developer, role)).with(SignedIn.csrfToken())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    long store(Map<String, Object> document) throws Exception {
        MvcResult result = mvc.perform(create(suggestion.recommendationId(), Map.of("document", document),
                PlatformRole.DEVELOPER)).andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asLong();
    }

    @Test
    void validVersionsAreStoredNumberedAndListedNewestFirst() throws Exception {
        mvc.perform(create(suggestion.recommendationId(), Map.of("name", "  twenty runs ",
                        "document", document(DDL, 20)), PlatformRole.DEVELOPER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.name").value("twenty runs"))
                .andExpect(jsonPath("$.sha256").value(org.hamcrest.Matchers.matchesPattern("[0-9a-f]{64}")))
                .andExpect(jsonPath("$.createdBy").value("D. D."))
                .andExpect(jsonPath("$.document.measurement.measuredRuns").value(20));
        store(document(DDL, 30));

        mvc.perform(get("/api/v1/suggestions/{id}/scenarios", suggestion.recommendationId())
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.draft").doesNotExist())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].version").value(2))
                .andExpect(jsonPath("$.items[0].name").doesNotExist())
                .andExpect(jsonPath("$.items[1].version").value(1));
    }

    @Test
    void documentsThatFailTheSchemaOrDescribeAnotherChangeAreRefusedWithEveryMessage() throws Exception {
        mvc.perform(create(suggestion.recommendationId(), Map.of("document", Map.of("schemaVersion", 2)),
                        PlatformRole.DEVELOPER))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_SCENARIO"))
                .andExpect(jsonPath("$.scenarioErrors.length()").value(org.hamcrest.Matchers.greaterThan(1)));
        mvc.perform(create(suggestion.recommendationId(), Map.of("document", document("CREATE INDEX x ON owners (id)",
                        20)), PlatformRole.DEVELOPER))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.scenarioErrors[0]").value("change.ddl differs from the suggestion's index: "
                        + DDL));
        Map<String, Object> otherStatement = new java.util.HashMap<>(document(DDL, 20));
        otherStatement.put("change", Map.of("kind", "CREATE_INDEX", "ddl", DDL,
                "statements", List.of(Map.of("sql", "select 1 from owners o where o.id = ?", "shapes",
                        List.of(Map.of("index", 1, "jdbcType", "INTEGER", "isNull", false, "length",
                                "NOT_APPLICABLE", "leadingWildcard", false, "trailingWildcard", false))))));
        mvc.perform(create(suggestion.recommendationId(), Map.of("document", otherStatement), PlatformRole.DEVELOPER))
                .andExpect(jsonPath("$.scenarioErrors[0]").value(org.hamcrest.Matchers.startsWith(
                        "change.statements: every statement must be the suggestion's statement")));
        Map<String, Object> nPlusOne = new java.util.HashMap<>(document(DDL, 20));
        nPlusOne.put("change", Map.of("kind", "N_PLUS_ONE_FIX",
                "childSql", "select v.id from visits v where v.pet_id = ?",
                "parent", Map.of("sql", "select p.id from pets p", "shapes", List.of()),
                "parentKey", Map.of("label", "id")));
        mvc.perform(create(suggestion.recommendationId(), Map.of("document", nPlusOne), PlatformRole.DEVELOPER))
                .andExpect(jsonPath("$.scenarioErrors[0]").value(
                        "change.kind is N_PLUS_ONE_FIX but the suggestion is CREATE_INDEX"));
        assertThat(admin.queryForObject("SELECT count(*) FROM scenario_version WHERE recommendation_id = ?",
                Long.class, suggestion.recommendationId())).isZero();
    }

    @Test
    void anAdministratorWithoutADeveloperRoleMayListButNotStore() throws Exception {
        mvc.perform(create(suggestion.recommendationId(), Map.of("document", document(DDL, 20)),
                        PlatformRole.ADMINISTRATOR))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/suggestions/{id}/scenarios", suggestion.recommendationId())
                        .with(SignedIn.as(developer, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/suggestions/{id}/scenarios", 999_999L)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound());
    }

    @Test
    void theDraftIsTheScenarioOfTheNewestFinishedVerification() throws Exception {
        long run = admin.queryForObject("""
                INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, order_seed, synthesis_seed,
                                              status, started_at, finished_at, evidence)
                VALUES (?, ?, ?, 1, 2, 'DONE', now(), now(), ?::jsonb) RETURNING id""", Long.class,
                suggestion.projectId(), suggestion.recommendationId(), snapshot,
                json.writeValueAsString(Map.of("scenario", document(DDL, 10))));

        mvc.perform(get("/api/v1/suggestions/{id}/scenarios", suggestion.recommendationId())
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.draftVerificationId").value(run))
                .andExpect(jsonPath("$.draft.change.ddl").value(DDL))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void aVerificationStartedFromAVersionTakesItsRunsSeedsAndLatency() throws Exception {
        long version = store(document(DDL, 25));
        MvcResult started = mvc.perform(post("/api/v1/suggestions/{id}/verifications", suggestion.recommendationId())
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("snapshotId", snapshot, "workloadId",
                                "GET /owners|24h", "repetitions", 10, "scenarioVersionId", version))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.repetitions").value(25)).andReturn();
        long id = json.readTree(started.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asLong();

        assertThat(admin.queryForMap("""
                SELECT warmup_runs, order_seed, synthesis_seed, latency_ms::text AS latency, scenario_version_id
                FROM verification_run WHERE id = ?""", id))
                .containsEntry("warmup_runs", 2).containsEntry("order_seed", 11L).containsEntry("synthesis_seed", 12L)
                .containsEntry("latency", "0.250").containsEntry("scenario_version_id", version);
    }

    @Test
    void aVersionOfAnotherSuggestionIsAFieldError() throws Exception {
        long version = store(document(DDL, 20));
        Suggestion other = fixtures.suggestion(suggestion.projectId(), "select o.id from owners o where o.city like ?");
        fixtures.requests(other, 3, Duration.ofHours(1));

        mvc.perform(post("/api/v1/suggestions/{id}/verifications", other.recommendationId())
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("snapshotId", snapshot, "workloadId",
                                "GET /owners|24h", "repetitions", 10, "scenarioVersionId", version))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("scenarioVersionId"));
    }
}
