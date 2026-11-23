package io.github.akulebyakin.qopt.platform.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.OptionalLong;

import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.security.SecurityConfig;
import io.github.akulebyakin.qopt.platform.security.TestPlatformUsers;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.Protocol;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Ingest API without a database: authentication, limits, parsing. Storage is mocked. */
// "test-admin-password" and the token below are test-only values, not real credentials
@WebMvcTest(controllers = IngestController.class, properties = {
        "qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password",
        "qopt.ingest.max-statements=10",
        "qopt.ingest.max-body-size=16KB"})
@Import({SecurityConfig.class, IngestConfig.class, TestPlatformUsers.class})
@ExtendWith(OutputCaptureExtension.class)
class IngestControllerTest {

    private static final String TOKEN = "A".repeat(43);

    @Autowired
    MockMvc mvc;

    @Autowired
    JsonMapper json;

    @MockitoBean
    ProjectService projects;

    @MockitoBean
    IngestRepository repository;

    @BeforeEach
    void knownToken() {
        when(projects.authenticate(any())).thenReturn(OptionalLong.empty());
        when(projects.authenticate(TOKEN)).thenReturn(OptionalLong.of(7));
        when(repository.store(anyLong(), any(), any())).thenReturn(42L);
    }

    private MockHttpServletRequestBuilder ingest(String body) {
        return post(Protocol.INGEST_PATH).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void validBatchIsStoredForTheTokensProject() throws Exception {
        mvc.perform(ingest(json.writeValueAsString(TestBatches.twoStatements()))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.batchId").value(42))
                .andExpect(jsonPath("$.statements").value(2));

        ArgumentCaptor<EventBatch> stored = ArgumentCaptor.forClass(EventBatch.class);
        verify(repository).store(eq(7L), stored.capture(), any());
        assertThat(stored.getValue()).isEqualTo(TestBatches.twoStatements());
    }

    @Test
    void readmeExampleParses() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isAccepted());
        ArgumentCaptor<EventBatch> stored = ArgumentCaptor.forClass(EventBatch.class);
        verify(repository).store(eq(7L), stored.capture(), any());
        assertThat(stored.getValue().statements().getFirst().params().getFirst().jdbcType()).isEqualTo("INTEGER");
        assertThat(stored.getValue().statements().getFirst().location().lineNumber()).isEqualTo(112);
    }

    @Test
    void missingTokenIs401AndNothingStored() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"));
        verifyNoInteractions(repository);
    }

    @Test
    void unknownTokenIs401AndNothingStored() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE).header("Authorization", "Bearer " + "B".repeat(43)))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(repository);
    }

    @Test
    void adminBasicCredentialsDoNotOpenIngest() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE).with(httpBasic("admin@example.org", "test-admin-password")))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(repository);
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mvc.perform(ingest("{\"protocolVersion\": 1, \"statements\": [").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        mvc.perform(ingest("null").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        mvc.perform(ingest(TestBatches.README_EXAMPLE + " {}").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }

    @Test
    void contractViolationsAre400() throws Exception {
        // missing required appName, null primitive, negative duration
        mvc.perform(ingest(TestBatches.README_EXAMPLE.replace("\"appName\": \"petclinic\",", ""))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        mvc.perform(ingest(TestBatches.README_EXAMPLE.replace("\"batchSize\": 1", "\"batchSize\": null"))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        mvc.perform(ingest(TestBatches.README_EXAMPLE.replace("412000", "-1"))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }

    @Test
    void unknownFieldsAre400() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE.replace("\"isNull\": false,", "\"isNull\": false, \"value\": \"secret\","))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        mvc.perform(ingest(TestBatches.README_EXAMPLE.replace("\"appName\"", "\"extra\": 1, \"appName\""))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }

    @Test
    void databaseFailureIs500WithoutLoggingTheMessage(CapturedOutput output) throws Exception {
        when(repository.store(anyLong(), any(), any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException(
                "Batch entry 1 insert into statement_event values (... 'select secret_sql_marker' ...)"));
        mvc.perform(ingest(TestBatches.README_EXAMPLE).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("batch not stored"));
        assertThat(output.getAll()).contains("Ingest batch not stored: project=7 database error (DataIntegrityViolationException)")
                .doesNotContain("secret_sql_marker");
    }

    @Test
    void unknownProtocolVersionIs400() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE.replace("\"protocolVersion\": 1", "\"protocolVersion\": 2"))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("unsupported protocolVersion 2, expected 1"));
        mvc.perform(ingest(TestBatches.README_EXAMPLE.replace("\"protocolVersion\": 1,", ""))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }

    @Test
    void tooManyStatementsIs400() throws Exception {
        mvc.perform(ingest(json.writeValueAsString(TestBatches.withStatements(11)))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("batch has 11 statements, limit is 10"));
        verifyNoInteractions(repository);
    }

    @Test
    void bodyLargerThanLimitIs400() throws Exception {
        String padded = TestBatches.README_EXAMPLE.replace("\"appName\"", "\"pad\": \"" + "x".repeat(17 * 1024) + "\", \"appName\"");
        mvc.perform(ingest(padded).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("request body larger than 16384 bytes"));
        verifyNoInteractions(repository);
    }

    @Test
    void neitherSqlNorBodyIsLogged(CapturedOutput output) throws Exception {
        mvc.perform(ingest(json.writeValueAsString(TestBatches.twoStatements()))
                .header("Authorization", "Bearer " + TOKEN)).andExpect(status().isAccepted());
        // a parser message would quote this token if it were logged
        mvc.perform(ingest("{\"protocolVersion\": qoptSecretMarker}").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());

        assertThat(output.getAll())
                .contains("Ingest batch stored: project=7 batch=42 statements=2")
                .doesNotContain(TestBatches.OWNERS_SQL)
                .doesNotContain("owners o1_0")
                .doesNotContain("qoptSecretMarker")
                .doesNotContain(TOKEN);
    }
}
