package io.github.akulebyakin.qopt.platform.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.platform.testsupport.FormSignIn;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.project.ProjectTokens;
import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.protocol.Protocol;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;

/** US7.1 and step 6 end to end inside the platform: registration, token check, parsing, storage. Needs Docker. */
@ExtendWith(OutputCaptureExtension.class)
class IngestIT extends AbstractPostgresIT {

    @Test
    void registeredProjectCanIngestAndRowsAreStored(CapturedOutput output) throws Exception {
        String token = registerProject("petclinic");

        ingest(token, TestBatches.twoStatements())
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.statements").value(2));

        long projectId = jdbc.queryForObject("SELECT id FROM project WHERE name = 'petclinic'", Long.class);
        Map<String, Object> batch = jdbc.queryForMap("SELECT * FROM ingest_batch");
        assertThat(batch).containsEntry("project_id", projectId)
                .containsEntry("app_name", "petclinic")
                .containsEntry("collector_version", "0.1.0")
                .containsEntry("dropped_events", 3L)
                .containsEntry("statement_count", 2)
                .containsEntry("protocol_version", 1);
        assertThat(batch.get("received_at")).isNotNull();

        assertThat(count("statement_event")).isEqualTo(2);
        Map<String, Object> owners = jdbc.queryForMap("""
                SELECT project_id, batch_id, request_id, endpoint, duration_ns, normalized_sql,
                       params->0->>'jdbcType' AS jdbc_type, params->0->>'isNull' AS is_null,
                       params->0->>'trailingWildcard' AS trailing, location_class, location_method,
                       location_line, batch_size, success,
                       (extract(epoch FROM started_at) * 1000)::bigint AS started_ms
                FROM """ + AnalysisRepository.STATEMENTS + """
                 s WHERE normalized_sql = ?""", TestBatches.OWNERS_SQL);
        assertThat(owners).containsEntry("project_id", projectId)
                .containsEntry("batch_id", batch.get("id"))
                .containsEntry("request_id", "6f1c2a")
                .containsEntry("endpoint", "GET /owners")
                .containsEntry("duration_ns", 412_000L)
                .containsEntry("jdbc_type", "VARCHAR")
                .containsEntry("is_null", "false")
                .containsEntry("trailing", "true")
                .containsEntry("location_class", "org.springframework.samples.petclinic.owner.OwnerController")
                .containsEntry("location_method", "processFindForm")
                .containsEntry("location_line", 112)
                .containsEntry("batch_size", 1)
                .containsEntry("success", true)
                .containsEntry("started_ms", 1793567999120L);
        Map<String, Object> visits = jdbc.queryForMap(
                "SELECT location_class, location_line FROM " + AnalysisRepository.STATEMENTS
                        + " s WHERE normalized_sql = ?",
                TestBatches.VISITS_SQL);
        assertThat(visits.get("location_class")).isNull();
        assertThat(visits.get("location_line")).isNull();

        // lookups the detector will use (per request: statement_event_project_request_idx)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM statement_event WHERE project_id = ? AND request_id = ?",
                Integer.class, projectId, "6f1c2a")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + AnalysisRepository.STATEMENTS
                        + " s WHERE project_id = ? AND endpoint = ?",
                Integer.class, projectId, "GET /owners")).isEqualTo(2);

        // the plain token is not stored, only its digest
        byte[] digest = jdbc.queryForObject("SELECT token_sha256 FROM project WHERE id = ?", byte[].class, projectId);
        assertThat(digest).isEqualTo(ProjectTokens.sha256(token));

        // logs carry counts only
        assertThat(output.getAll()).contains("statements=2")
                .doesNotContain("owners o1_0")
                .doesNotContain(token);
    }

    @Test
    void readmeExampleIsAccepted() throws Exception {
        String token = registerProject("readme");
        ingest(token, TestBatches.README_EXAMPLE).andExpect(status().isAccepted());
        assertThat(count("statement_event")).isEqualTo(1);
    }

    @Test
    void batchesAreStoredUnderTheTokensProject() throws Exception {
        String first = registerProject("first");
        String second = registerProject("second");
        ingest(second, TestBatches.twoStatements()).andExpect(status().isAccepted());
        ingest(first, TestBatches.withStatements(3)).andExpect(status().isAccepted());

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM statement_event s JOIN project p ON p.id = s.project_id WHERE p.name = 'second'""",
                Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM statement_event s JOIN project p ON p.id = s.project_id WHERE p.name = 'first'""",
                Integer.class)).isEqualTo(3);
    }

    @Test
    void invalidTokenIs401AndNothingIsStored() throws Exception {
        registerProject("petclinic");

        ingest(ProjectTokens.generate(), TestBatches.twoStatements())
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"));
        ingest("not-a-token", TestBatches.twoStatements()).andExpect(status().isUnauthorized());
        mvc.perform(post(Protocol.INGEST_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(TestBatches.twoStatements())))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(Protocol.INGEST_PATH).with(httpBasic(ADMIN_USER, ADMIN_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(TestBatches.twoStatements())))
                .andExpect(status().isUnauthorized());

        assertThat(count("ingest_batch")).isZero();
        assertThat(count("statement_event")).isZero();
    }

    @Test
    void malformedOrOversizedBatchIs400AndNothingIsStored() throws Exception {
        String token = registerProject("petclinic");

        ingest(token, "{\"protocolVersion\": 1, \"statements\": [{").andExpect(status().isBadRequest());
        ingest(token, TestBatches.README_EXAMPLE.replace("\"protocolVersion\": 1", "\"protocolVersion\": 99"))
                .andExpect(status().isBadRequest());
        ingest(token, TestBatches.withStatements(51)).andExpect(status().isBadRequest());
        String oversized = TestBatches.README_EXAMPLE.replace("\"appName\"",
                "\"pad\": \"" + "x".repeat(65 * 1024) + "\", \"appName\"");
        ingest(token, oversized).andExpect(status().isBadRequest());

        assertThat(count("ingest_batch")).isZero();
        assertThat(count("statement_event")).isZero();
    }

    @Test
    void nulCharactersAndOutOfRangeTimestampsAre400AndNothingIsStored(CapturedOutput output) throws Exception {
        String token = registerProject("petclinic");
        String ex = TestBatches.README_EXAMPLE;
        // JSON escapes, so the parsed strings contain a real NUL, which PostgreSQL text and jsonb reject
        String nul = "\\u0000";
        for (String body : new String[] {
                ex.replace("from visits", "from" + nul + " visits"),
                ex.replace("\"GET /owners\"", "\"GET /owners" + nul + "\""),
                ex.replace("\"appName\": \"petclinic\"", "\"appName\": \"pet" + nul + "clinic\""),
                ex.replace("\"requestId\": \"6f1c2a\"", "\"requestId\": \"6f1c2a" + nul + "\""),
                ex.replace("\"jdbcType\": \"INTEGER\"", "\"jdbcType\": \"INTEGER" + nul + "\""),
                ex.replace("1793568000000", String.valueOf(Long.MAX_VALUE)),
                ex.replace("1793567999120", "-5")}) {
            ingest(token, body).andExpect(status().isBadRequest());
        }
        assertThat(count("ingest_batch")).isZero();
        assertThat(count("statement_event")).isZero();
        assertThat(output.getAll()).doesNotContain("from visits").doesNotContain("ERROR");
    }

    @Test
    void databaseFailureIs500RollsBackTheWholeBatchAndLogsNoSql(CapturedOutput output) throws Exception {
        String token = registerProject("petclinic");
        // a constraint that only the second statement's SQL text violates: the batch row is already inserted when
        // the database rejects the text
        adminJdbc.execute("ALTER TABLE statement_text ADD CONSTRAINT it_reject_visits"
                + " CHECK (normalized_sql NOT LIKE '%from visits%')");
        try {
            ingest(token, TestBatches.twoStatements())
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.error").value("batch not stored"));
        } finally {
            adminJdbc.execute("ALTER TABLE statement_text DROP CONSTRAINT it_reject_visits");
        }

        assertThat(count("ingest_batch")).isZero();
        assertThat(count("statement_event")).isZero();
        assertThat(count("statement_text")).isZero();
        assertThat(count("query_fingerprint")).isZero();
        assertThat(output.getAll()).contains("Ingest batch not stored: project=")
                .doesNotContain("from visits")
                .doesNotContain("owners o1_0")
                .doesNotContain("trailingWildcard")
                .doesNotContain("it_reject_visits")
                .doesNotContain(token);

        // the platform keeps working after the failure
        ingest(token, TestBatches.twoStatements()).andExpect(status().isAccepted());
        assertThat(count("statement_event")).isEqualTo(2);
    }

    @Test
    void registrationPageShowsTokenOnceAndItWorks() throws Exception {
        var session = FormSignIn.session(mvc, ADMIN_USER, ADMIN_PASSWORD);
        String page = mvc.perform(post("/projects").session(session).with(csrf())
                        .param("name", "ui-project"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn().getResponse().getContentAsString();
        Matcher m = Pattern.compile("id=\"access-key\"[^>]*value=\"([A-Za-z0-9_-]{43})\"").matcher(page);
        assertThat(m.find()).as("token field on the result page").isTrue();
        String token = m.group(1);

        String list = mvc.perform(get("/projects").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(list).contains("ui-project").doesNotContain(token);

        ingest(token, TestBatches.twoStatements()).andExpect(status().isAccepted());
    }

    @Test
    void registrationRejectsDuplicateAndBlankNames() throws Exception {
        registerProject("petclinic");
        mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"petclinic\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"  \"}"))
                .andExpect(status().isBadRequest());
        // the page answers 409 with ERR-03, also for another letter case (issue #62)
        mvc.perform(post("/projects").session(FormSignIn.session(mvc, ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .param("name", "PetClinic"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"PETCLINIC\"}"))
                .andExpect(status().isConflict());
        assertThat(count("project")).isEqualTo(1);
    }

    @Test
    void registrationNeedsAdmin() throws Exception {
        mvc.perform(post("/api/v1/projects").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"x\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, "wrong")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"x\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(count("project")).isZero();
    }
}
