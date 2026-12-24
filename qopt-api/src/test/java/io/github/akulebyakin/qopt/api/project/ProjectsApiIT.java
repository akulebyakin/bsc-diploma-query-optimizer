package io.github.akulebyakin.qopt.api.project;

import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.EventProbe;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.api.testsupport.TestAccounts;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Projects end to end (B8): {@code listProjects}, {@code registerProject}, {@code getProject}, {@code getConnection}
 * and {@code createAccessKey} against the migrated database with its synthetic test data, Kafka and the real filter
 * chain.
 */
class ProjectsApiIT extends AbstractApiIT {

    static long admin;
    static long developer;

    final JdbcTemplate db = ApiDatabase.adminJdbc();

    @BeforeAll
    static void accounts() {
        admin = TestAccounts.create("Petra Admin", PlatformRole.ADMINISTRATOR);
        developer = TestAccounts.create("Dan Developer", PlatformRole.DEVELOPER);
    }

    // ---------------------------------------------------------------- listProjects

    @Test
    void listShowsTheProjectsOfAMemberWithTheirFigures() throws Exception {
        mvc.perform(get("/api/v1/projects").with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'petclinic-demo')].hasSnapshot").value(hasItem(true)))
                .andExpect(jsonPath("$[?(@.name == 'empty-project')].hasSnapshot").value(hasItem(false)))
                .andExpect(jsonPath("$[?(@.name == 'empty-project')].queriesLast24h").value(hasItem(0)))
                .andExpect(jsonPath("$[?(@.name == 'empty-project')].openProblems").value(hasItem(0)));
    }

    @Test
    void listCountsMatchTheDatabase() throws Exception {
        Map<String, Object> expected = db.queryForMap("""
                SELECT p.id,
                       (SELECT count(*) FROM statement_event e
                         WHERE e.project_id = p.id AND e.started_at >= now() - interval '24 hours') AS queries,
                       (SELECT count(*) FROM problem pr WHERE pr.project_id = p.id AND pr.status = 'OPEN') AS open
                  FROM project p WHERE p.name = 'petclinic-demo'""");

        mvc.perform(get("/api/v1/projects/" + expected.get("id")).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("petclinic-demo"))
                .andExpect(jsonPath("$.queriesLast24h").value(((Number) expected.get("queries")).intValue()))
                .andExpect(jsonPath("$.openProblems").value(((Number) expected.get("open")).intValue()))
                .andExpect(jsonPath("$.hasSnapshot").value(true));
    }

    @Test
    void listNeedsOneStatementWhateverTheNumberOfProjects() throws Exception {
        MockHttpServletRequestBuilder list = get("/api/v1/projects").with(SignedIn.as(developer, PlatformRole.DEVELOPER));
        assertStatementCount(mvc, statements, list, 2).andExpect(status().isOk());
        long before = statements.count();
        for (int i = 0; i < 50; i++) {
            insertProject("bulk-" + UUID.randomUUID());
        }
        assertStatementCount(mvc, statements, list, 2).andExpect(status().isOk());
        assertThat(statements.count()).isEqualTo(before);
    }

    @Test
    void aGuestGets401() throws Exception {
        mvc.perform(get("/api/v1/projects"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ---------------------------------------------------------------- registerProject

    @Test
    void registerReturnsTheKeyOnceAndStoresOnlyItsDigest() throws Exception {
        String name = "Shop " + UUID.randomUUID();
        String body = mvc.perform(registerRequest(name).with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Location", startsWith("/api/v1/projects/")))
                .andExpect(jsonPath("$.project.name").value(name))
                .andExpect(jsonPath("$.project.queriesLast24h").value(0))
                .andExpect(jsonPath("$.project.openProblems").value(0))
                .andExpect(jsonPath("$.project.hasSnapshot").value(false))
                .andExpect(jsonPath("$.project.registeredAt").isNotEmpty())
                .andExpect(jsonPath("$.accessKey").value(matchesPattern("[A-Za-z0-9_-]{43}")))
                .andExpect(jsonPath("$.settings", hasSize(4)))
                .andReturn().getResponse().getContentAsString();
        String key = JsonPath.read(body, "$.accessKey");
        long id = ((Number) JsonPath.read(body, "$.project.id")).longValue();

        Map<String, Object> row = db.queryForMap(
                "SELECT token_sha256, token_hint, created_by_user_id FROM project WHERE id = ?", id);
        assertThat((byte[]) row.get("token_sha256")).isEqualTo(sha256(key));
        assertThat(row.get("token_hint")).isEqualTo(key.substring(39));
        assertThat(((Number) row.get("created_by_user_id")).longValue()).isEqualTo(admin);
        List<String> settings = JsonPath.read(body, "$.settings");
        assertThat(settings).containsExactly("qopt.enabled=true", "qopt.token=" + key,
                "qopt.collector-url=<platform address>", "qopt.app-packages=<base package of your application>");
        assertThat(db.queryForObject("SELECT count(*) FROM project WHERE token_sha256 = convert_to(?, 'UTF8')",
                Long.class, key)).as("the plain key is not stored").isZero();
    }

    @Test
    void registrationIsAuditedWithTheActingAdministrator() throws Exception {
        String body = mvc.perform(registerRequest("Audited " + UUID.randomUUID())
                        .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.project.id")).longValue();

        assertThat(TestAccounts.auditActors("project", id)).containsExactly(admin);
    }

    @Test
    void aNameTakenInAnyLetterCaseIsAConflict() throws Exception {
        mvc.perform(registerRequest("PETCLINIC-Demo").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROJECT_NAME_TAKEN"))
                .andExpect(jsonPath("$.projectName").value("PETCLINIC-Demo"));
    }

    @Test
    void theNameIsStrippedBeforeTheCheck() throws Exception {
        mvc.perform(registerRequest("  petclinic-demo  ").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.projectName").value("petclinic-demo"));
    }

    @Test
    void aBlankNameIsRequired() throws Exception {
        mvc.perform(registerRequest("   ").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
    }

    @Test
    void aNameOver100CharactersIsTooLong() throws Exception {
        mvc.perform(registerRequest("x".repeat(101)).with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_LONG"));
    }

    /** Boundary values of the name (contract: 1 to 100 characters after stripping; V-04, V-05). */
    @Test
    void aNameOfExactly100CharactersIsAccepted() throws Exception {
        String hundred = "n".repeat(64) + UUID.randomUUID().toString().substring(0, 36);
        mvc.perform(registerRequest(hundred).with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.project.name").value(hundred));
        String one = UUID.randomUUID().toString().substring(0, 1);
        mvc.perform(registerRequest(" " + one + " ").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.project.name").value(one));
    }

    /** ADR 0073: a person who has just signed up registers a project and owns it. */
    @Test
    void everyRoleMayRegisterAndOwnsTheProject() throws Exception {
        for (PlatformRole role : PlatformRole.values()) {
            long person = TestAccounts.outsider("Rita Registers", role);
            String body = mvc.perform(registerRequest("Own " + UUID.randomUUID()).with(SignedIn.as(person, role)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.project.canManage").value(true))
                    .andReturn().getResponse().getContentAsString();
            long id = ((Number) JsonPath.read(body, "$.project.id")).longValue();
            mvc.perform(get("/api/v1/projects/" + id).with(SignedIn.as(person, role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.canManage").value(true));
        }
    }

    @Test
    void registrationWithoutCsrfTokenIsRefused() throws Exception {
        mvc.perform(post("/api/v1/projects").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}")
                        .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- getProject, getConnection

    @Test
    void anUnknownProjectIsNotFound() throws Exception {
        for (String path : List.of("/api/v1/projects/987654321", "/api/v1/projects/987654321/connection")) {
            mvc.perform(get(path).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
    }

    @Test
    void aNewProjectWaitsForData() throws Exception {
        long id = register("Waiting " + UUID.randomUUID());
        Map<String, Object> row = db.queryForMap("SELECT token_hint, token_created_at FROM project WHERE id = ?", id);

        mvc.perform(get("/api/v1/projects/" + id + "/connection").with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("WAITING"))
                .andExpect(jsonPath("$.firstQueryAt").isEmpty())
                .andExpect(jsonPath("$.queries").value(0))
                .andExpect(jsonPath("$.endpoints").value(0))
                .andExpect(jsonPath("$.tokenHint").value(row.get("token_hint")))
                .andExpect(jsonPath("$.waitingSince").isNotEmpty())
                .andExpect(jsonPath("$.tokenCreatedAt").isNotEmpty());
    }

    @Test
    void aProjectWhoseDataIsOldIsSilent() throws Exception {
        Map<String, Object> expected = db.queryForMap("""
                SELECT p.id, (SELECT count(*) FROM statement_event e WHERE e.project_id = p.id) AS queries,
                       (SELECT count(*) FROM endpoint en WHERE en.project_id = p.id) AS endpoints
                  FROM project p WHERE p.name = 'petclinic-demo'""");
        assertThat(((Number) expected.get("queries")).longValue()).isPositive();

        assertStatementCount(mvc, statements, get("/api/v1/projects/" + expected.get("id") + "/connection")
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)), 3)
                .andExpect(status().isOk())
                // demo data was received days ago and has no contact row: times come from ingest_batch (ADR 0060)
                .andExpect(jsonPath("$.state").value("SILENT"))
                .andExpect(jsonPath("$.lastDataAt").isNotEmpty())
                .andExpect(jsonPath("$.rejectedRequests").value(0))
                .andExpect(jsonPath("$.firstQueryAt").isNotEmpty())
                .andExpect(jsonPath("$.queries").value(((Number) expected.get("queries")).intValue()))
                .andExpect(jsonPath("$.endpoints").value(((Number) expected.get("endpoints")).intValue()))
                // test data keys are from before migration V13: no hint
                .andExpect(jsonPath("$.tokenHint").isEmpty());
    }

    // ---------------------------------------------------------------- createAccessKey

    @Test
    void aNewKeyReplacesTheOldDigestAndIsPublishedAfterCommit() throws Exception {
        long id = register("Rotate " + UUID.randomUUID());
        byte[] oldDigest = db.queryForObject("SELECT token_sha256 FROM project WHERE id = ?", byte[].class, id);

        try (EventProbe probe = EventProbe.open(Topics.PROJECT_KEY_ROTATED)) {
            String body = mvc.perform(post("/api/v1/projects/" + id + "/access-key").with(SignedIn.csrfToken())
                            .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.project.id").value(id))
                    .andExpect(jsonPath("$.settings", hasSize(4)))
                    .andReturn().getResponse().getContentAsString();
            String key = JsonPath.read(body, "$.accessKey");

            byte[] newDigest = db.queryForObject("SELECT token_sha256 FROM project WHERE id = ?", byte[].class, id);
            assertThat(newDigest).isEqualTo(sha256(key)).isNotEqualTo(oldDigest);
            // the replaced key is kept so that ingest can count requests that still carry it (ADR 0060)
            assertThat(db.queryForObject("SELECT previous_token_sha256 FROM collector_contact WHERE project_id = ?",
                    byte[].class, id)).isEqualTo(oldDigest);
            List<ConsumerRecord<String, String>> records = probe.awaitAtLeast(1, Duration.ofSeconds(20));
            assertThat(records).filteredOn(r -> r.key().equals(Long.toString(id))).hasSize(1)
                    .first().satisfies(r -> assertThat(r.value()).contains("\"projectId\":" + id));
        }
        assertThat(TestAccounts.auditActors("project", id)).containsExactly(admin, admin);
    }

    @Test
    void anUnknownProjectGetsNoKeyAndNoEvent() throws Exception {
        try (EventProbe probe = EventProbe.open(Topics.PROJECT_KEY_ROTATED)) {
            mvc.perform(post("/api/v1/projects/987654321/access-key").with(SignedIn.csrfToken())
                            .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
            assertThat(probe.pollFor(Duration.ofSeconds(2))).isEmpty();
        }
    }

    @Test
    void aMemberWhoIsNotTheOwnerMayNotCreateAKey() throws Exception {
        long id = register("Keyless " + UUID.randomUUID());
        byte[] digest = db.queryForObject("SELECT token_sha256 FROM project WHERE id = ?", byte[].class, id);
        for (PlatformRole role : List.of(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA)) {
            mvc.perform(post("/api/v1/projects/" + id + "/access-key").with(SignedIn.csrfToken())
                            .with(SignedIn.as(developer, role)))
                    .andExpect(status().isForbidden());
        }
        assertThat(db.queryForObject("SELECT token_sha256 FROM project WHERE id = ?", byte[].class, id))
                .isEqualTo(digest);
    }

    // ---------------------------------------------------------------- helpers

    private long register(String name) throws Exception {
        String body = mvc.perform(registerRequest(name).with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.project.id")).longValue();
    }

    static MockHttpServletRequestBuilder registerRequest(String name) {
        return post("/api/v1/projects").with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name.replace("\"", "\\\"") + "\"}");
    }

    private void insertProject(String name) {
        db.update("INSERT INTO project (name, token_sha256) VALUES (?, sha256(convert_to(?, 'UTF8')))", name, name);
    }

    static byte[] sha256(String key) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
    }
}
