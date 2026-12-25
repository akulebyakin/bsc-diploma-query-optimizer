package io.github.akulebyakin.qopt.api.analysis;

import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import io.github.akulebyakin.qopt.api.config.CacheConfig;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.KafkaRecords;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures.Suggestion;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.events.AnalysisCompleted;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.observability.TraceReferences;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Step B10 acceptance for analyses on demand: {@code POST /projects/{id}/analyses} publishes
 * {@code AnalysisRequested} with the trace context of the request and answers 202; the latest analysis is read from
 * {@code analysis_run}, cached in Redis and evicted by {@code AnalysisCompleted}. Needs Docker.
 */
class AnalysisApiIT extends AbstractApiIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    JsonMapper json;

    @Autowired
    CacheManager caches;

    final PlatformFixtures fixtures = new PlatformFixtures();
    long admin;
    long developer;
    long project;

    @BeforeEach
    void setUp() {
        admin = fixtures.user("Ada Admin", PlatformRole.ADMINISTRATOR);
        developer = fixtures.user("Dana Developer", PlatformRole.DEVELOPER);
        project = fixtures.project();
    }

    @Test
    void anAdministratorRequestsAnAnalysisAndTheEventCarriesTheTraceId() throws Exception {
        Map<TopicPartition, Long> mark = KafkaRecords.mark(Topics.ANALYSIS_REQUESTED);

        MvcResult result = mvc.perform(post("/api/v1/projects/{id}/analyses", project)
                        .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)).with(SignedIn.csrfToken()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.projectId").value(project))
                .andExpect(jsonPath("$.requestedAt").isString())
                .andReturn();
        String traceId = result.getResponse().getHeader(TraceReferences.TRACE_ID_HEADER);

        ConsumerRecord<String, String> record = KafkaRecords.after(Topics.ANALYSIS_REQUESTED, mark, 1, TIMEOUT)
                .stream().filter(r -> r.key().equals(Long.toString(project))).findFirst().orElseThrow();
        JsonNode event = json.readTree(record.value());
        assertThat(event.get("projectId").asLong()).isEqualTo(project);
        assertThat(new String(record.headers().lastHeader("traceparent").value(), StandardCharsets.UTF_8))
                .startsWith("00-" + traceId + "-");
    }

    @ParameterizedTest(name = "start analysis as {0}")
    @EnumSource(PlatformRole.class)
    void onlyAnAdministratorMayRequestAnAnalysis(PlatformRole role) throws Exception {
        var result = mvc.perform(post("/api/v1/projects/{id}/analyses", project)
                .with(SignedIn.as(developer, role)).with(SignedIn.csrfToken()));
        if (role == PlatformRole.ADMINISTRATOR) {
            result.andExpect(status().isAccepted());
        } else {
            result.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void anUnknownProjectIs404() throws Exception {
        mvc.perform(post("/api/v1/projects/{id}/analyses", Long.MAX_VALUE)
                        .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)).with(SignedIn.csrfToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/v1/projects/{id}/analyses/latest", Long.MAX_VALUE)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound());
    }

    @Test
    void theLatestRunIsCachedUntilTheWorkerReportsTheNextOne() throws Exception {
        mvc.perform(get("/api/v1/projects/{id}/analyses/latest", project)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        long snapshot = fixtures.snapshot(project, null);
        Suggestion suggestion = fixtures.suggestion(project);
        fixtures.analysisRun(project, null, Duration.ofHours(2), suggestion.problemId(), 0);
        long latest = fixtures.analysisRun(project, snapshot, Duration.ofHours(1), suggestion.problemId(), 1);

        assertStatementCount(mvc, statements, get("/api/v1/projects/{id}/analyses/latest", project)
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER)), 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(latest))
                .andExpect(jsonPath("$.projectId").value(project))
                .andExpect(jsonPath("$.snapshotId").value(snapshot))
                .andExpect(jsonPath("$.statements").value(1026))
                .andExpect(jsonPath("$.requests").value(74))
                .andExpect(jsonPath("$.fullScanStatus").value("DONE"))
                .andExpect(jsonPath("$.problemsDetected").value(1));

        long newer = fixtures.analysisRun(project, null, Duration.ofMinutes(1), suggestion.problemId(), 0);
        statements.reset();
        mvc.perform(get("/api/v1/projects/{id}/analyses/latest", project)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.id").value(latest));
        assertThat(statements.count()).as("cached; only the membership is read (ADR 0073)").isOne();

        KafkaRecords.send(Topics.ANALYSIS_COMPLETED, Long.toString(project),
                json.writeValueAsString(AnalysisCompleted.of(Instant.now(), project, newer)));
        await().atMost(TIMEOUT).untilAsserted(() ->
                assertThat(caches.getCache(CacheConfig.LATEST_ANALYSIS).get(project)).isNull());
        mvc.perform(get("/api/v1/projects/{id}/analyses/latest", project)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.id").value(newer))
                .andExpect(jsonPath("$.snapshotId").isEmpty())
                .andExpect(jsonPath("$.fullScanStatus").value("SKIPPED"))
                .andExpect(jsonPath("$.problemsDetected").value(0));
    }
}
