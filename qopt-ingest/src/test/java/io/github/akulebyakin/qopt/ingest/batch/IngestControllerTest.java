package io.github.akulebyakin.qopt.ingest.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.OptionalLong;

import io.github.akulebyakin.qopt.ingest.batch.IngestMetrics.Result;
import io.github.akulebyakin.qopt.ingest.config.IngestProperties;
import io.github.akulebyakin.qopt.ingest.config.SecurityConfig;
import io.github.akulebyakin.qopt.ingest.key.ProjectKeyService;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.Protocol;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Ingest API without a database: authentication, limits, parsing, meters. Storage is mocked. */
// the key below is a test-only value, not a real credential
@WebMvcTest(controllers = IngestController.class, properties = {
        "qopt.ingest.max-statements=10",
        "qopt.ingest.max-body-size=16KB"})
@Import(SecurityConfig.class)
@EnableConfigurationProperties(IngestProperties.class)
@ExtendWith(OutputCaptureExtension.class)
class IngestControllerTest {

    private static final String TOKEN = "A".repeat(43);

    @Autowired
    MockMvc mvc;

    @Autowired
    JsonMapper json;

    @MockitoBean
    ProjectKeyService keys;

    @MockitoBean
    IngestService ingest;

    @MockitoBean
    IngestMetrics metrics;

    @BeforeEach
    void knownToken() {
        when(keys.authenticate(any())).thenReturn(OptionalLong.empty());
        when(keys.authenticate(TOKEN)).thenReturn(OptionalLong.of(7));
        when(ingest.store(anyLong(), any())).thenReturn(42L);
        when(ingest.storeMapping(anyLong(), any())).thenReturn(9L);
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
        verify(ingest).store(eq(7L), stored.capture());
        assertThat(stored.getValue()).isEqualTo(TestBatches.twoStatements());
        verify(metrics).accepted(2);
    }

    @Test
    void emptyBatchIsAHeartbeat() throws Exception {
        mvc.perform(ingest(json.writeValueAsString(new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0, java.util.List.of())))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.statements").value(0));

        verify(ingest).heartbeat(eq(7L), any());
        verify(ingest, org.mockito.Mockito.never()).store(anyLong(), any());
    }

    @Test
    void bearerPrefixIsCaseInsensitive() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE).header("Authorization", "bearer " + TOKEN))
                .andExpect(status().isAccepted());
    }

    @Test
    void readmeExampleParses() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isAccepted());
        ArgumentCaptor<EventBatch> stored = ArgumentCaptor.forClass(EventBatch.class);
        verify(ingest).store(eq(7L), stored.capture());
        assertThat(stored.getValue().statements().getFirst().params().getFirst().jdbcType()).isEqualTo("INTEGER");
        assertThat(stored.getValue().statements().getFirst().location().lineNumber()).isEqualTo(112);
    }

    @Test
    void missingTokenIs401AndNothingStored() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.error").value("missing or invalid project token"));
        verifyNoInteractions(ingest);
        verify(metrics).refused(Result.UNAUTHORIZED);
    }

    @Test
    void unknownTokenIs401AndNothingStored() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE).header("Authorization", "Bearer " + "B".repeat(43)))
                .andExpect(status().isUnauthorized());
        mvc.perform(ingest(TestBatches.README_EXAMPLE).header("Authorization", "Basic " + TOKEN))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(ingest);
    }

    @Test
    void basicCredentialsDoNotOpenIngest() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE).with(httpBasic("admin@example.org", "test-password")))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(ingest);
    }

    @Test
    void otherPathsAreDeniedWithoutCountingABatch() throws Exception {
        mvc.perform(get("/api/v1/projects")).andExpect(status().isUnauthorized());
        // a project key opens the ingest endpoint only
        mvc.perform(get("/api/v1/projects").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized());
        verify(metrics, never()).refused(Result.UNAUTHORIZED);
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mvc.perform(ingest("{\"protocolVersion\": 1, \"statements\": [").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        mvc.perform(ingest("null").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("empty batch"));
        mvc.perform(ingest(TestBatches.README_EXAMPLE + " {}").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(ingest);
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
        verifyNoInteractions(ingest);
    }

    @Test
    void unknownFieldsAre400() throws Exception {
        mvc.perform(ingest(TestBatches.README_EXAMPLE.replace("\"isNull\": false,", "\"isNull\": false, \"value\": \"secret\","))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        mvc.perform(ingest(TestBatches.README_EXAMPLE.replace("\"appName\"", "\"extra\": 1, \"appName\""))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(ingest);
    }

    @Test
    void databaseFailureIs500WithoutLoggingTheMessage(CapturedOutput output) throws Exception {
        when(ingest.store(anyLong(), any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException(
                "Batch entry 1 insert into statement_event values (... 'select secret_sql_marker' ...)"));
        mvc.perform(ingest(TestBatches.README_EXAMPLE).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("batch not stored"));
        assertThat(output.getAll()).contains("Ingest batch not stored: project=7 database error (DataIntegrityViolationException)")
                .doesNotContain("secret_sql_marker");
        verify(metrics).refused(Result.FAILED);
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
        verifyNoInteractions(ingest);
    }

    @Test
    void tooManyStatementsIs400() throws Exception {
        mvc.perform(ingest(json.writeValueAsString(TestBatches.withStatements(11)))
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("batch has 11 statements, limit is 10"));
        verifyNoInteractions(ingest);
        verify(metrics).refused(Result.REJECTED);
    }

    @Test
    void bodyLargerThanLimitIs400() throws Exception {
        String padded = TestBatches.README_EXAMPLE.replace("\"appName\"", "\"pad\": \"" + "x".repeat(17 * 1024) + "\", \"appName\"");
        mvc.perform(ingest(padded).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("request body larger than 16384 bytes"));
        verifyNoInteractions(ingest);
    }

    @Test
    void bodyWithoutContentLengthIsCutAtTheLimit() throws Exception {
        String padded = TestBatches.README_EXAMPLE.replace("\"appName\"", "\"pad\": \"" + "x".repeat(17 * 1024) + "\", \"appName\"");
        mvc.perform(ingest(padded).header("Authorization", "Bearer " + TOKEN)
                        .with(request -> {
                            request.removeHeader("Content-Length");
                            return request;
                        }))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(ingest);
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

    private MockHttpServletRequestBuilder mapping(String body) {
        return post(Protocol.MAPPING_PATH).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + TOKEN);
    }

    @Test
    void mappingReportIsStoredForTheTokensProject() throws Exception {
        mvc.perform(mapping(json.writeValueAsString(TestBatches.mappingReport())))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.reportId").value(9))
                .andExpect(jsonPath("$.entities").value(1));
        ArgumentCaptor<MappingReport> stored = ArgumentCaptor.forClass(MappingReport.class);
        verify(ingest).storeMapping(eq(7L), stored.capture());
        assertThat(stored.getValue()).isEqualTo(TestBatches.mappingReport());
        verify(ingest, never()).store(anyLong(), any());
    }

    @Test
    void mappingReportWithASettingOutsideTheListIsRejected() throws Exception {
        String body = json.writeValueAsString(TestBatches.mappingReport())
                .replace("hibernate.jdbc.batch_size", "hibernate.connection.password");
        mvc.perform(mapping(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("settings has a key outside MappingReport.SETTINGS"));
        verify(ingest, never()).storeMapping(anyLong(), any());
    }

    @Test
    void mappingReportWithAnUnknownFieldOrNoTokenIsRefused() throws Exception {
        String body = json.writeValueAsString(TestBatches.mappingReport());
        mvc.perform(mapping(body.replaceFirst("\\{", "{\"password\":\"x\",")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("malformed JSON or contract violation"));
        mvc.perform(post(Protocol.MAPPING_PATH).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(mapping("null")).andExpect(status().isBadRequest());
        mvc.perform(mapping("x".repeat(17 * 1024))).andExpect(status().isBadRequest());
        verify(ingest, never()).storeMapping(anyLong(), any());
    }
}
