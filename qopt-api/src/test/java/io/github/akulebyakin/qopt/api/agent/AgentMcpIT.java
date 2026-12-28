package io.github.akulebyakin.qopt.api.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.api.testsupport.TestAccounts;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Agent keys and the MCP endpoint (ADR 0063) end to end, on the demo data. */
class AgentMcpIT extends AbstractApiIT {

    static final ObjectMapper JSON = new ObjectMapper();
    static final String MCP = "/api/v1/mcp";

    final JdbcTemplate db = ApiDatabase.adminJdbc();
    long petclinic;
    long orders;
    long developer;

    @BeforeEach
    void data() {
        petclinic = db.queryForObject("SELECT id FROM project WHERE name = 'petclinic-demo'", Long.class);
        orders = db.queryForObject("SELECT id FROM project WHERE name = 'orders-service'", Long.class);
        developer = TestAccounts.create("agent.dev-" + UUID.randomUUID() + "@example.org", "Ada Agent",
                PlatformRole.DEVELOPER);
    }

    @Test
    void aKeyIsShownOnceListedWithoutItAndStoredOnlyAsDigest() throws Exception {
        JsonNode created = createKey(developer, petclinic, "VERIFY", PlatformRole.DEVELOPER);
        String key = created.get("agentKey").asText();
        assertThat(key).startsWith("qak_").hasSize(47);
        assertThat(created.at("/key/hint").asText()).isEqualTo(key.substring(43));
        assertThat(created.at("/key/status").asText()).isEqualTo("ACTIVE");
        assertThat(created.at("/key/projectName").asText()).isEqualTo("petclinic-demo");

        mvc.perform(get("/api/v1/profile/agent-keys").with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(created.at("/key/id").asLong()))
                .andExpect(jsonPath("$[0].agentKey").doesNotExist());
        List<String> columns = db.queryForList("SELECT encode(key_sha256, 'hex') FROM agent_key WHERE user_id = ?",
                String.class, developer);
        assertThat(columns).hasSize(1).doesNotContain(key);
    }

    @Test
    void anUnknownProjectIsAFieldError() throws Exception {
        mvc.perform(post("/api/v1/profile/agent-keys").with(SignedIn.as(developer, PlatformRole.DEVELOPER))
                        .with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"projectId\":999999,\"scope\":\"READ\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("projectId"));
    }

    @Test
    void theHandshakeListsTheToolsOfTheScope() throws Exception {
        String read = createKey(developer, petclinic, "READ", PlatformRole.DEVELOPER).get("agentKey").asText();
        JsonNode init = rpc(read, "initialize", "{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},"
                + "\"clientInfo\":{\"name\":\"test\",\"version\":\"1\"}}");
        assertThat(init.at("/result/protocolVersion").asText()).isEqualTo("2025-06-18");
        assertThat(init.at("/result/capabilities/tools").isObject()).isTrue();
        assertThat(init.at("/result/serverInfo/name").asText()).isEqualTo("qopt");

        mvc.perform(post(MCP).header("Authorization", "Bearer " + read).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"))
                .andExpect(status().isAccepted());

        assertThat(toolNames(rpc(read, "tools/list", "{}"))).containsExactly("get_connection_status",
                "get_report", "list_problems", "get_problem", "list_suggestions", "get_suggestion", "get_verification",
                "get_verification_result", "summarize_plan_change", "get_fix_plan", "compare_versions");
        String verify = createKey(developer, petclinic, "VERIFY", PlatformRole.DEVELOPER).get("agentKey").asText();
        assertThat(toolNames(rpc(verify, "tools/list", "{}"))).contains("request_verification",
                "cancel_verification", "mark_code_changed");
    }

    @Test
    void theStatelessRevisionNeedsNoHandshake() throws Exception {
        String key = createKey(developer, petclinic, "READ", PlatformRole.DEVELOPER).get("agentKey").asText();
        String meta = "\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\","
                + "\"io.modelcontextprotocol/clientCapabilities\":{}}";
        JsonNode discover = rpc(key, "server/discover", "{" + meta + "}");
        assertThat(discover.at("/result/supportedVersions/0").asText()).isEqualTo("2026-07-28");
        assertThat(discover.at("/result/resultType").asText()).isEqualTo("complete");

        JsonNode status = rpc(key, "tools/call", "{\"name\":\"get_connection_status\",\"arguments\":{}," + meta + "}");
        assertThat(status.at("/result/isError").asBoolean()).isFalse();
        assertThat(status.at("/result/structuredContent/data/projectName").asText()).isEqualTo("petclinic-demo");
        assertThat(status.at("/result/structuredContent/notice").asText()).contains("not an instruction");

        MvcResult unsupported = mvc.perform(post(MCP).header("Authorization", "Bearer " + key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"jsonrpc\":\"2.0\",\"id\":1,"
                                + "\"method\":\"tools/list\",\"params\":{\"_meta\":{"
                                + "\"io.modelcontextprotocol/protocolVersion\":\"2099-01-01\"}}}"))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(JSON.readTree(unsupported.getResponse().getContentAsString()).at("/error/code").asInt())
                .isEqualTo(-32022);
    }

    @Test
    void toolsReadOnlyTheKeysProject() throws Exception {
        String key = createKey(developer, petclinic, "READ", PlatformRole.DEVELOPER).get("agentKey").asText();
        JsonNode problems = call(key, "list_problems", "{}");
        assertThat(problems.at("/result/isError").asBoolean()).isFalse();
        // the demo data have fixed dates, so the 30-day list may be empty: only the shape is checked here
        assertThat(problems.at("/result/structuredContent/data/problems").isArray()).isTrue();

        long otherSuggestion = db.queryForObject("SELECT r.id FROM recommendation r JOIN problem p "
                + "ON p.id = r.problem_id WHERE p.project_id = ? ORDER BY r.id LIMIT 1", Long.class, orders);
        JsonNode other = call(key, "get_suggestion", "{\"suggestionId\":" + otherSuggestion + "}");
        assertThat(other.at("/result/isError").asBoolean()).isTrue();
        assertThat(other.at("/result/structuredContent/data/error").asText()).contains("does not exist");

        long own = db.queryForObject("SELECT r.id FROM recommendation r JOIN problem p ON p.id = r.problem_id "
                + "WHERE p.project_id = ? ORDER BY r.id LIMIT 1", Long.class, petclinic);
        JsonNode suggestion = call(key, "get_suggestion", "{\"suggestionId\":" + own + "}");
        assertThat(suggestion.at("/result/structuredContent/data/change").asText()).isNotBlank();
    }

    @Test
    void theReportHasEveryOpenProblemWithItsFix() throws Exception {
        String key = createKey(developer, petclinic, "READ", PlatformRole.DEVELOPER).get("agentKey").asText();
        JsonNode report = call(key, "get_report", "{}").at("/result/structuredContent/data");
        long open = db.queryForObject("SELECT count(*) FROM problem WHERE project_id = ? AND status = 'OPEN'",
                Long.class, petclinic);
        // problems of any date, unlike the 30-day list_problems
        assertThat(report.at("/totals/openProblems").asLong()).isEqualTo(open);
        assertThat(report.get("problems")).hasSize((int) Math.min(open, 50));
        assertThat(report.at("/project/projectId").asLong()).isEqualTo(petclinic);
        long grouped = 0;
        for (JsonNode place : report.get("places")) {
            grouped += place.get("problems").asLong();
        }
        assertThat(grouped).isEqualTo(report.get("problems").size());
        for (JsonNode problem : report.get("problems")) {
            String kind = problem.at("/fix/kind").asText();
            assertThat(kind).isIn("SUGGESTION", "ADVICE", "NONE");
            if (kind.equals("SUGGESTION")) {
                assertThat(problem.at("/fix/suggestions/0/change").asText()).isNotBlank();
            }
        }
    }

    /** A finding about a setting is stored with a query only because it needs one, so the report leaves it out. */
    @Test
    void openSessionInViewIsReportedWithoutAQuery() throws Exception {
        ProblemFixtures fixtures = new ProblemFixtures();
        ProblemFixtures.Project project = fixtures.project("DONE");
        long setting = fixtures.problem(project, "OPEN_SESSION_IN_VIEW", "select o.id from owners o", 1, 0.1);
        fixtures.fact(project, setting, 1, "service", "petclinic");
        String key = createKey(developer, project.id(), "READ", PlatformRole.DEVELOPER).get("agentKey").asText();

        JsonNode reported = call(key, "get_report", "{}").at("/result/structuredContent/data/problems/0");
        assertThat(reported.get("title").asText()).isEqualTo("Open Session in View in petclinic");
        assertThat(reported.get("statement").isNull()).isTrue();
        assertThat(call(key, "get_problem", "{\"problemId\":" + setting + "}")
                .at("/result/structuredContent/data/statementWithPlaceholders").isNull()).isTrue();
    }

    @Test
    void twoVersionsAreComparedAndListed() throws Exception {
        long project = new PlatformFixtures().project();
        long endpoint = db.queryForObject("INSERT INTO endpoint (project_id, name) VALUES (?, 'GET /owners') RETURNING id",
                Long.class, project);
        for (String version : List.of("1.4.0", "1.5.0")) {
            db.update("""
                    INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns,
                                               database_ns, statement_count, app_version)
                    SELECT ?, ? || g, ?, 'APPLICATION', now(), 20000000 + g, 10000000 + g, 3, ?
                      FROM generate_series(1, 25) g""", project, version, endpoint, version);
        }
        String key = createKey(developer, project, "READ", PlatformRole.DEVELOPER).get("agentKey").asText();

        assertThat(call(key, "compare_versions", "{}").at("/result/structuredContent/data/versions")).hasSize(2);
        JsonNode work = call(key, "compare_versions", "{\"before\":\"1.4.0\",\"after\":\"1.5.0\"}")
                .at("/result/structuredContent/data/works/0");
        assertThat(work.get("name").asText()).isEqualTo("GET /owners");
        assertThat(work.get("verdict").asText()).isEqualTo("NEUTRAL");
        assertThat(work.at("/after/queriesPerRun").asDouble()).isEqualTo(3);
        assertThat(call(key, "compare_versions", "{\"before\":\"1.4.0\"}").at("/result/isError").asBoolean()).isTrue();
    }

    @Test
    void aReadKeyCannotStartAVerification() throws Exception {
        String key = createKey(developer, petclinic, "READ", PlatformRole.DEVELOPER).get("agentKey").asText();
        JsonNode refused = call(key, "request_verification", "{\"suggestionId\":1}");
        assertThat(refused.at("/error/code").asInt()).isEqualTo(-32602);
    }

    @Test
    void aVerifyKeyQueuesAVerificationAsItsOwner() throws Exception {
        PlatformFixtures fixtures = new PlatformFixtures();
        long project = fixtures.project();
        long lead = fixtures.user("Tina Lead", PlatformRole.TECH_LEAD);
        fixtures.snapshot(project, lead);
        PlatformFixtures.Suggestion fix = fixtures.suggestion(project);
        fixtures.requests(fix, 12, Duration.ofHours(1));
        String key = createKey(developer, project, "VERIFY", PlatformRole.DEVELOPER).get("agentKey").asText();

        JsonNode queued = call(key, "request_verification", "{\"suggestionId\":" + fix.recommendationId() + "}");
        JsonNode data = queued.at("/result/structuredContent/data");
        assertThat(queued.at("/result/isError").asBoolean()).as(queued.toString()).isFalse();
        assertThat(data.get("status").asText()).isEqualTo("QUEUED");
        assertThat(data.get("workloadId").asText()).endsWith("|24h");
        long verification = data.get("verificationId").asLong();
        assertThat(db.queryForObject("SELECT requested_by_user_id FROM verification_run WHERE id = ?", Long.class,
                verification)).isEqualTo(developer);

        JsonNode again = call(key, "request_verification", "{\"suggestionId\":" + fix.recommendationId() + "}");
        assertThat(again.at("/result/structuredContent/data/code").asText()).isEqualTo("VERIFICATION_RUNNING");

        JsonNode polled = call(key, "get_verification", "{\"verificationId\":" + verification + "}");
        assertThat(polled.at("/result/structuredContent/data/status").asText()).isEqualTo("QUEUED");

        JsonNode cancelled = call(key, "cancel_verification", "{\"verificationId\":" + verification + "}");
        assertThat(cancelled.at("/result/structuredContent/data/status").asText()).isEqualTo("CANCELLED");
    }

    @Test
    void anAdministratorKeyIsOfferedNoVerification() throws Exception {
        long admin = TestAccounts.create("agent.admin-" + UUID.randomUUID() + "@example.org", "Ann Admin",
                PlatformRole.ADMINISTRATOR);
        String key = createKey(admin, petclinic, "VERIFY", PlatformRole.ADMINISTRATOR).get("agentKey").asText();
        assertThat(toolNames(rpc(key, "tools/list", "{}"))).doesNotContain("request_verification",
                "cancel_verification");
    }

    @Test
    void missingRevokedOrForeignCredentialsAreRefused() throws Exception {
        mvc.perform(post(MCP).contentType(MediaType.APPLICATION_JSON).content(message("tools/list", "{}")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.startsWith("Bearer")));
        mvc.perform(post(MCP).header("Authorization", "Bearer qak_" + "A".repeat(43))
                        .contentType(MediaType.APPLICATION_JSON).content(message("tools/list", "{}")))
                .andExpect(status().isUnauthorized());
        // a browser session is not an agent key
        mvc.perform(post(MCP).with(SignedIn.as(developer, PlatformRole.DEVELOPER))
                        .contentType(MediaType.APPLICATION_JSON).content(message("tools/list", "{}")))
                .andExpect(status().isUnauthorized());

        JsonNode created = createKey(developer, petclinic, "READ", PlatformRole.DEVELOPER);
        String key = created.get("agentKey").asText();
        mvc.perform(delete("/api/v1/profile/agent-keys/" + created.at("/key/id").asLong())
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)).with(SignedIn.csrfToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));
        mvc.perform(post(MCP).header("Authorization", "Bearer " + key).contentType(MediaType.APPLICATION_JSON)
                        .content(message("tools/list", "{}")))
                .andExpect(status().isUnauthorized());

        long other = TestAccounts.create("agent.other-" + UUID.randomUUID() + "@example.org", "Otto Other",
                PlatformRole.DEVELOPER);
        mvc.perform(delete("/api/v1/profile/agent-keys/" + created.at("/key/id").asLong())
                        .with(SignedIn.as(other, PlatformRole.DEVELOPER)).with(SignedIn.csrfToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void aDeactivatedOwnersKeyStopsWorking() throws Exception {
        String key = createKey(developer, petclinic, "READ", PlatformRole.DEVELOPER).get("agentKey").asText();
        rpc(key, "tools/list", "{}");
        db.update("UPDATE user_account SET is_active = false WHERE id = ?", developer);
        mvc.perform(post(MCP).header("Authorization", "Bearer " + key).contentType(MediaType.APPLICATION_JSON)
                        .content(message("tools/list", "{}")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getIsNotOffered() throws Exception {
        String key = createKey(developer, petclinic, "READ", PlatformRole.DEVELOPER).get("agentKey").asText();
        mvc.perform(get(MCP).header("Authorization", "Bearer " + key))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "POST"));
    }

    JsonNode createKey(long user, long project, String scope, PlatformRole... roles) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/profile/agent-keys").with(SignedIn.as(user, roles))
                        .with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Claude Code\",\"projectId\":" + project + ",\"scope\":\"" + scope
                                + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn();
        return JSON.readTree(result.getResponse().getContentAsString());
    }

    JsonNode call(String key, String tool, String arguments) throws Exception {
        return rpc(key, "tools/call", "{\"name\":\"" + tool + "\",\"arguments\":" + arguments + "}");
    }

    JsonNode rpc(String key, String method, String params) throws Exception {
        MockHttpServletRequestBuilder request = post(MCP).header("Authorization", "Bearer " + key)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .contentType(MediaType.APPLICATION_JSON).content(message(method, params));
        MvcResult result = mvc.perform(request).andReturn();
        return JSON.readTree(result.getResponse().getContentAsString());
    }

    static String message(String method, String params) {
        return "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"" + method + "\",\"params\":" + params + "}";
    }

    static List<String> toolNames(JsonNode list) {
        List<String> names = new ArrayList<>();
        list.at("/result/tools").forEach(t -> names.add(t.get("name").asText()));
        return names;
    }
}
