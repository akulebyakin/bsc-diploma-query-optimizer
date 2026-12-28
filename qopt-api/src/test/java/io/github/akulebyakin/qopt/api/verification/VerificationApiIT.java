package io.github.akulebyakin.qopt.api.verification;

import static io.github.akulebyakin.qopt.api.testsupport.PageBounds.assertPageIsBounded;
import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.config.CacheConfig;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.KafkaRecords;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures.Suggestion;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.events.VerificationCompleted;
import io.github.akulebyakin.qopt.commons.observability.TraceReferences;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Step B10 acceptance for verifications (docs/backend/implementation-plan.md): every operation end to end on
 * PostgreSQL, Kafka, Redis and the real filter chain; the role matrix including "cancel own vs any" (UX spec 3.3);
 * the trace ID of the HTTP request in the Kafka record; the worker's completion (its writes, done here as
 * {@code app_admin}) shown by the API; statement counts. Needs Docker.
 */
class VerificationApiIT extends AbstractApiIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    JsonMapper json;

    @Autowired
    CacheManager caches;

    final PlatformFixtures fixtures = new PlatformFixtures();
    long developer;
    long otherDeveloper;
    long techLead;
    long project;
    long snapshot;
    Suggestion suggestion;

    @BeforeEach
    void setUp() {
        developer = fixtures.user("Dana Developer", PlatformRole.DEVELOPER);
        otherDeveloper = fixtures.user("Oleg Other", PlatformRole.DEVELOPER);
        techLead = fixtures.user("Tina Lead", PlatformRole.TECH_LEAD);
        project = fixtures.project();
        snapshot = fixtures.snapshot(project, techLead);
        suggestion = fixtures.suggestion(project);
        fixtures.requests(suggestion, 12, Duration.ofHours(1));
        fixtures.requests(suggestion, 5, Duration.ofDays(3));
    }

    private String body(long snapshotId, String workloadId, Object repetitions) {
        return json.writeValueAsString(Map.of("snapshotId", snapshotId, "workloadId", workloadId,
                "repetitions", repetitions));
    }

    private MockHttpServletRequestBuilder start(long suggestionId, String body, long userId, PlatformRole... roles) {
        return post("/api/v1/suggestions/{id}/verifications", suggestionId)
                .with(SignedIn.as(userId, roles)).with(SignedIn.csrfToken())
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletRequestBuilder cancel(long verificationId, long userId, PlatformRole... roles) {
        return patch("/api/v1/verifications/{id}", verificationId)
                .with(SignedIn.as(userId, roles)).with(SignedIn.csrfToken())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CANCELLED\"}");
    }

    private JsonNode read(MvcResult result) throws java.io.UnsupportedEncodingException {
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private long startAsDeveloper() throws Exception {
        MvcResult result = mvc.perform(start(suggestion.recommendationId(),
                        body(snapshot, "GET /owners|24h", 10), developer, PlatformRole.DEVELOPER))
                .andExpect(status().isCreated()).andReturn();
        return read(result).get("id").asLong();
    }

    // ------------------------------------------------------------------ options

    @Test
    void optionsListWorkloadsWithRecordedRequestsAndTheProjectsCopies() throws Exception {
        long older = fixtures.snapshot(project, null);

        assertStatementCount(mvc, statements, get("/api/v1/suggestions/{id}/verification-options",
                suggestion.recommendationId()).with(SignedIn.as(developer, PlatformRole.DEVELOPER)), 7)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workloads[0].id").value("GET /owners|24h"))
                .andExpect(jsonPath("$.workloads[0].label").value("Recorded executions of the query, last 24 hours"))
                .andExpect(jsonPath("$.workloads[0].requests").value(12))
                .andExpect(jsonPath("$.workloads[1].id").value("GET /owners|7d"))
                .andExpect(jsonPath("$.workloads[1].requests").value(17))
                .andExpect(jsonPath("$.workloads[2].requests").value(17))
                .andExpect(jsonPath("$.snapshots.length()").value(2))
                .andExpect(jsonPath("$.snapshots[0].id").value(older))
                .andExpect(jsonPath("$.snapshots[1].id").value(snapshot))
                .andExpect(jsonPath("$.snapshots[1].registeredBy").value("T. L."))
                .andExpect(jsonPath("$.snapshots[1].serverVersion").value("18.0"))
                .andExpect(jsonPath("$.defaultRepetitions").value(10))
                .andExpect(jsonPath("$.minRepetitions").value(10))
                .andExpect(jsonPath("$.maxRepetitions").value(50));

        assertThat(caches.getCache(CacheConfig.RECORDED_REQUESTS).get(suggestion.recommendationId()))
                .as("recorded requests cached in Redis").isNotNull();
    }

    @Test
    void optionsOfAnUnknownSuggestionAre404() throws Exception {
        mvc.perform(get("/api/v1/suggestions/{id}/verification-options", Long.MAX_VALUE)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void aGuestGets401() throws Exception {
        mvc.perform(get("/api/v1/suggestions/{id}/verification-options", suggestion.recommendationId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ------------------------------------------------------------------ start

    @Test
    void startQueuesTheJobAndPublishesTheEventWithTheTraceIdOfTheRequest() throws Exception {
        Map<TopicPartition, Long> mark = KafkaRecords.mark(Topics.VERIFICATION_REQUESTED);

        MvcResult result = mvc.perform(start(suggestion.recommendationId(), body(snapshot, "GET /owners|7d", 12),
                        developer, PlatformRole.DEVELOPER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.suggestionId").value(suggestion.recommendationId()))
                .andExpect(jsonPath("$.suggestionTitle").value("Index on owners(last_name) for prefix search"))
                .andExpect(jsonPath("$.problemId").value(suggestion.problemId()))
                .andExpect(jsonPath("$.requestedBy").value("D. D."))
                .andExpect(jsonPath("$.repetitions").value(12))
                .andExpect(jsonPath("$.queuePosition").isNumber())
                .andExpect(jsonPath("$.startedAt").isEmpty())
                .andExpect(jsonPath("$.verdict").isEmpty())
                .andReturn();
        long id = read(result).get("id").asLong();
        String traceId = result.getResponse().getHeader(TraceReferences.TRACE_ID_HEADER);
        assertThat(traceId).as("trace ID response header").matches("[0-9a-f]{32}");

        Map<String, Object> row = fixtures.admin().queryForMap("SELECT * FROM verification_run WHERE id = ?", id);
        assertThat(row).containsEntry("status", "QUEUED")
                .containsEntry("project_id", project)
                .containsEntry("recommendation_id", suggestion.recommendationId())
                .containsEntry("snapshot_id", snapshot)
                .containsEntry("requested_by_user_id", developer)
                .containsEntry("repetitions", 12)
                .containsEntry("warmup_runs", 3);

        List<ConsumerRecord<String, String>> records = KafkaRecords.after(Topics.VERIFICATION_REQUESTED, mark, 1,
                TIMEOUT);
        ConsumerRecord<String, String> record = records.stream()
                .filter(r -> json.readTree(r.value()).get("verificationId").asLong() == id)
                .findFirst().orElseThrow();
        assertThat(record.key()).isEqualTo(Long.toString(project));
        JsonNode event = json.readTree(record.value());
        assertThat(event.get("projectId").asLong()).isEqualTo(project);
        assertThat(event.get("schemaVersion").asInt()).isEqualTo(1);
        assertThat(record.headers().lastHeader("__TypeId__")).as("no type headers (ADR 0018)").isNull();
        String traceparent = new String(record.headers().lastHeader("traceparent").value(), StandardCharsets.UTF_8);
        assertThat(traceparent).as("W3C trace context of the HTTP request (ADR 0023)")
                .startsWith("00-" + traceId + "-");

        Long audited = fixtures.admin().queryForObject("""
                SELECT count(*) FROM audit_log WHERE table_name = 'verification_run' AND row_pk = ?
                  AND action = 'INSERT' AND actor_user_id = ?""", Long.class, Long.toString(id), developer);
        assertThat(audited).as("audit row carries the acting user").isEqualTo(1);
    }

    @Test
    void aSecondStartWhileOneIsActiveIs409WithTheRunningId() throws Exception {
        long running = startAsDeveloper();
        Map<TopicPartition, Long> mark = KafkaRecords.mark(Topics.VERIFICATION_REQUESTED);

        mvc.perform(start(suggestion.recommendationId(), body(snapshot, "GET /owners|24h", 10), techLead,
                        PlatformRole.TECH_LEAD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERIFICATION_RUNNING"))
                .andExpect(jsonPath("$.runningVerificationId").value(running));

        assertThat(fixtures.admin().queryForObject(
                "SELECT count(*) FROM verification_run WHERE recommendation_id = ?", Long.class,
                suggestion.recommendationId())).isEqualTo(1);
        assertThat(KafkaRecords.after(Topics.VERIFICATION_REQUESTED, mark, 1, Duration.ofSeconds(3)).stream()
                .map(r -> json.readTree(r.value()).get("projectId").asLong()))
                .as("no event for a refused start").doesNotContain(project);
    }

    @Test
    void preconditionsAndFieldsAreChecked() throws Exception {
        long withoutCopy = fixtures.project();
        Suggestion noCopy = fixtures.suggestion(withoutCopy);
        fixtures.requests(noCopy, 3, Duration.ofHours(1));
        mvc.perform(start(noCopy.recommendationId(), body(snapshot, "GET /owners|24h", 10), developer,
                        PlatformRole.DEVELOPER))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NO_SNAPSHOT"));

        Suggestion idle = fixtures.suggestion(project, "select p.id from pets p where p.owner_id = ?");
        fixtures.requests(idle, 2, Duration.ofDays(10));
        mvc.perform(start(idle.recommendationId(), body(snapshot, "GET /owners|24h", 10), developer,
                        PlatformRole.DEVELOPER))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NO_WORKLOAD"));

        // a constant that the collector masked cannot be replayed, so such executions are no workload (ADR 0098)
        Suggestion masked = fixtures.suggestion(project, "select p.id from pets p where p.type_id = ? and p.sex = ?");
        fixtures.requests(masked, 2, Duration.ofHours(1));
        fixtures.admin().update("UPDATE statement_event SET params = params - 1 WHERE statement_text_id = ?",
                masked.statementTextId());
        mvc.perform(start(masked.recommendationId(), body(snapshot, "GET /owners|24h", 10), developer,
                        PlatformRole.DEVELOPER))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NO_WORKLOAD"));

        expectFieldError(body(snapshot, "GET /owners|24h", 9), "repetitions", "OUT_OF_RANGE");
        expectFieldError(body(snapshot, "GET /owners|24h", 51), "repetitions", "OUT_OF_RANGE");
        expectFieldError("{\"snapshotId\":" + snapshot + ",\"repetitions\":10}", "workloadId", "REQUIRED");
        expectFieldError(body(snapshot, "GET /vets|24h", 10), "workloadId", "FORMAT");
        expectFieldError(body(snapshot, "GET /owners|1y", 10), "workloadId", "FORMAT");
        expectFieldError(body(snapshot, "", 10), "workloadId", "FORMAT");
        long otherProjectsCopy = fixtures.snapshot(withoutCopy, null);
        expectFieldError(body(otherProjectsCopy, "GET /owners|24h", 10), "snapshotId", "FORMAT");

        mvc.perform(start(Long.MAX_VALUE, body(snapshot, "GET /owners|24h", 10), developer, PlatformRole.DEVELOPER))
                .andExpect(status().isNotFound());
        assertThat(fixtures.admin().queryForObject("SELECT count(*) FROM verification_run WHERE project_id IN (?, ?)",
                Long.class, project, withoutCopy)).isZero();
    }

    @Test
    void aSuggestionWhoseStatementChangesDataIsRefusedWithoutAJob() throws Exception {
        Suggestion write = fixtures.suggestion(project, "update owners set city = ? where id = ?");
        fixtures.requests(write, 4, Duration.ofHours(1));
        Map<TopicPartition, Long> mark = KafkaRecords.mark(Topics.VERIFICATION_REQUESTED);

        mvc.perform(start(write.recommendationId(), body(snapshot, "GET /owners|24h", 10), developer,
                        PlatformRole.DEVELOPER))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("STATEMENT_CHANGES_DATA"));
        // checked before the copy: an unknown snapshotId does not turn it into a field error
        mvc.perform(start(write.recommendationId(), body(Long.MAX_VALUE, "GET /owners|24h", 10), techLead,
                        PlatformRole.TECH_LEAD))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("STATEMENT_CHANGES_DATA"));

        assertThat(fixtures.admin().queryForObject(
                "SELECT count(*) FROM verification_run WHERE recommendation_id = ?", Long.class,
                write.recommendationId())).isZero();
        assertThat(KafkaRecords.after(Topics.VERIFICATION_REQUESTED, mark, 1, Duration.ofSeconds(3)).stream()
                .map(r -> json.readTree(r.value()).get("projectId").asLong()))
                .as("no event for a refused start").doesNotContain(project);
    }

    private void expectFieldError(String body, String field, String code) throws Exception {
        mvc.perform(start(suggestion.recommendationId(), body, developer, PlatformRole.DEVELOPER))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(code));
    }

    @ParameterizedTest(name = "start as {0}")
    @EnumSource(PlatformRole.class)
    void startFollowsTheRoleMatrix(PlatformRole role) throws Exception {
        long user = fixtures.user("Role Holder", role);
        var result = mvc.perform(start(suggestion.recommendationId(), body(snapshot, "GET /owners|24h", 10), user,
                role));
        if (role == PlatformRole.ADMINISTRATOR) {
            result.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        } else {
            result.andExpect(status().isCreated());
        }
    }

    @Test
    void startWithoutCsrfTokenIs403() throws Exception {
        mvc.perform(post("/api/v1/suggestions/{id}/verifications", suggestion.recommendationId())
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER))
                        .contentType(MediaType.APPLICATION_JSON).content(body(snapshot, "GET /owners|24h", 10)))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ status and list

    @Test
    void getShowsStatusAndQueuePosition() throws Exception {
        long id = startAsDeveloper();
        // an index suggestion is replayed without added latency; only N+1 suggestions get the setting (ADR 0035)
        assertThat(fixtures.admin().queryForObject("SELECT latency_ms::text FROM verification_run WHERE id = ?",
                String.class, id)).isEqualTo("0.000");

        assertStatementCount(mvc, statements, get("/api/v1/verifications/{id}", id)
                .with(SignedIn.as(otherDeveloper, PlatformRole.DEVELOPER)), 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.queuePosition").isNumber())
                .andExpect(jsonPath("$.step").isEmpty());

        fixtures.claim(id);
        mvc.perform(get("/api/v1/verifications/{id}", id).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.queuePosition").isEmpty())
                .andExpect(jsonPath("$.startedAt").isNotEmpty())
                .andExpect(jsonPath("$.step").value(1))
                .andExpect(jsonPath("$.run").isEmpty());

        // what the worker stores while it replays (ADR 0103)
        fixtures.admin().update("UPDATE verification_run SET progress_step = 3, progress_run = 7 WHERE id = ?", id);
        mvc.perform(get("/api/v1/verifications/{id}", id).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.step").value(3))
                .andExpect(jsonPath("$.run").value(7));

        mvc.perform(get("/api/v1/verifications/{id}", Long.MAX_VALUE)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound());
    }

    @Test
    void listIsPagedNewestFirstWithAConstantNumberOfStatements() throws Exception {
        long first = startAsDeveloper();
        fixtures.claim(first);
        fixtures.finish(first, 10);

        int maxForOne = (int) count(get("/api/v1/projects/{id}/verifications", project)
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER)));
        for (int i = 0; i < 4; i++) {
            Suggestion more = fixtures.suggestion(project, "select x" + i + " from t" + i);
            fixtures.queuedVerification(more, snapshot, i % 2 == 0 ? developer : null);
        }
        long newest = fixtures.queuedVerification(fixtures.suggestion(project, "select z from z"), snapshot,
                techLead);

        assertStatementCount(mvc, statements, get("/api/v1/projects/{id}/verifications", project)
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER)), maxForOne)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(6))
                .andExpect(jsonPath("$.items[0].id").value(newest))
                .andExpect(jsonPath("$.items[0].requestedBy").value("T. L."))
                .andExpect(jsonPath("$.items[5].id").value(first))
                .andExpect(jsonPath("$.items[5].verdict").value("IMPROVES"))
                .andExpect(jsonPath("$.items[5].durationSeconds").isNumber())
                .andExpect(jsonPath("$.page.totalElements").value(6))
                .andExpect(jsonPath("$.page.size").value(50));

        mvc.perform(get("/api/v1/projects/{id}/verifications", project).param("page", "1").param("size", "4")
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.page.number").value(1))
                .andExpect(jsonPath("$.page.totalPages").value(2));

        mvc.perform(get("/api/v1/projects/{id}/verifications", project).param("size", "201")
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
        mvc.perform(get("/api/v1/projects/{id}/verifications", project).param("page", "-1")
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(get("/api/v1/projects/{id}/verifications", Long.MAX_VALUE)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound());
    }

    private long count(MockHttpServletRequestBuilder request) throws Exception {
        statements.reset();
        mvc.perform(request).andExpect(status().isOk());
        return statements.count();
    }

    // ------------------------------------------------------------------ cancel

    @Test
    void aPageWhoseOffsetOverflowsIsAFieldError() throws Exception {
        assertPageIsBounded(mvc, () -> get("/api/v1/projects/{id}/verifications", project)
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER)));
    }

    @Test
    void theRequesterCancelsTheirOwnQueuedVerification() throws Exception {
        long id = startAsDeveloper();

        mvc.perform(cancel(id, developer, PlatformRole.DEVELOPER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.queuePosition").isEmpty());

        assertThat(fixtures.admin().queryForObject("SELECT status FROM verification_run WHERE id = ?", String.class,
                id)).isEqualTo(VerificationStatus.CANCELLED.name());
        // the suggestion can be verified again
        mvc.perform(start(suggestion.recommendationId(), body(snapshot, "GET /owners|24h", 10), developer,
                PlatformRole.DEVELOPER)).andExpect(status().isCreated());
    }

    @Test
    void someoneElsesVerificationOnlyATechLeadMayCancel() throws Exception {
        long id = startAsDeveloper();

        mvc.perform(cancel(id, otherDeveloper, PlatformRole.DEVELOPER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        long dba = fixtures.user("Dora Dba", PlatformRole.DBA);
        mvc.perform(cancel(id, dba, PlatformRole.DBA)).andExpect(status().isForbidden());
        long admin = fixtures.user("Ada Admin", PlatformRole.ADMINISTRATOR);
        mvc.perform(cancel(id, admin, PlatformRole.ADMINISTRATOR))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mvc.perform(cancel(id, techLead, PlatformRole.TECH_LEAD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void aStartedJobIsNotCancellable() throws Exception {
        long id = startAsDeveloper();
        fixtures.claim(id);

        mvc.perform(cancel(id, developer, PlatformRole.DEVELOPER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERIFICATION_NOT_CANCELLABLE"));
        assertThat(fixtures.admin().queryForObject("SELECT status FROM verification_run WHERE id = ?", String.class,
                id)).isEqualTo("RUNNING");
    }

    @Test
    void cancelChecksItsBodyAndTheId() throws Exception {
        long id = startAsDeveloper();
        mvc.perform(patch("/api/v1/verifications/{id}", id)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("status"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("FORMAT"));
        mvc.perform(patch("/api/v1/verifications/{id}", id)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(cancel(Long.MAX_VALUE, techLead, PlatformRole.TECH_LEAD)).andExpect(status().isNotFound());
        assertThat(fixtures.admin().queryForObject("SELECT status FROM verification_run WHERE id = ?", String.class,
                id)).isEqualTo("QUEUED");
    }

    // ------------------------------------------------------------------ result and completion

    @Test
    void afterTheWorkerFinishedTheApiShowsTheVerdictAndTheCompletionEventEvictsTheOptions() throws Exception {
        long id = startAsDeveloper();
        mvc.perform(get("/api/v1/verifications/{id}/result", id)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound());

        // the worker claims, replays and stores the evidence; its verdict trigger sets DONE and VERIFIED
        fixtures.claim(id);
        fixtures.finish(id, 10);
        mvc.perform(get("/api/v1/suggestions/{id}/verification-options", suggestion.recommendationId())
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER))).andExpect(status().isOk());
        assertThat(caches.getCache(CacheConfig.RECORDED_REQUESTS).get(suggestion.recommendationId())).isNotNull();

        assertStatementCount(mvc, statements, get("/api/v1/verifications/{id}/result", id)
                .with(SignedIn.as(otherDeveloper, PlatformRole.DEVELOPER)), 12) // + problems (ADR 0034), membership (ADR 0073), saving (ADR 0086)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification.status").value("DONE"))
                .andExpect(jsonPath("$.verification.verdict").value("IMPROVES"))
                .andExpect(jsonPath("$.verification.step").value(4))
                .andExpect(jsonPath("$.verdict").value("IMPROVES"))
                .andExpect(jsonPath("$.ratio").value(0.1))
                .andExpect(jsonPath("$.ciLower").value(0.09))
                .andExpect(jsonPath("$.ciUpper").value(0.11))
                .andExpect(jsonPath("$.baselineCv").value(0.03))
                .andExpect(jsonPath("$.neutralLower").value(0.95))
                .andExpect(jsonPath("$.neutralUpper").value(1.05))
                .andExpect(jsonPath("$.cvLimit").value(0.1))
                .andExpect(jsonPath("$.before.medianMs").value(100.0))
                .andExpect(jsonPath("$.after.medianMs").value(10.0))
                .andExpect(jsonPath("$.after.queriesPerRequest").value(2.0))
                .andExpect(jsonPath("$.measurements.length()").value(20))
                .andExpect(jsonPath("$.measurements[0].sequenceNo").value(7))
                .andExpect(jsonPath("$.workload").value("Recorded executions of the query, last 24 hours"))
                .andExpect(jsonPath("$.saving").isEmpty()) // no recorded request times
                .andExpect(jsonPath("$.planBefore").value("[{\"Plan\":{\"Node Type\":\"Seq Scan\"}}]"))
                .andExpect(jsonPath("$.planAfter").value("[{\"Plan\":{\"Node Type\":\"Index Scan\"}}]"))
                .andExpect(jsonPath("$.queries[0].label").value("child"))
                .andExpect(jsonPath("$.queries[0].before.runs").value(2.0))
                .andExpect(jsonPath("$.queries[0].before.ms").value(100.0))
                .andExpect(jsonPath("$.queries[0].after").isEmpty())
                .andExpect(jsonPath("$.queries[1].after.ms").value(10.0))
                .andExpect(jsonPath("$.conditions.warmupRuns").value(3))
                .andExpect(jsonPath("$.conditions.memoryLimitMb").value(1024))
                .andExpect(jsonPath("$.conditions.latencyMs").value(0.5))
                .andExpect(jsonPath("$.conditions.imageDigest").value(org.hamcrest.Matchers.startsWith("sha256:")))
                .andExpect(jsonPath("$.snapshotName").isString())
                .andExpect(jsonPath("$.suggestion.id").value(suggestion.recommendationId()))
                .andExpect(jsonPath("$.suggestion.status").value("VERIFIED"))
                .andExpect(jsonPath("$.suggestion.kind").value("CREATE_INDEX"))
                // the same title as the suggestion and problem pages give this problem (ProblemTexts)
                .andExpect(jsonPath("$.suggestion.problemTitle").value("Search without an index: owners"))
                .andExpect(jsonPath("$.suggestion.change")
                        .value("CREATE INDEX qopt_owners_last_name_idx ON public.owners (last_name)"))
                .andExpect(jsonPath("$.suggestion.changesData").value(false))
                .andExpect(jsonPath("$.suggestion.verdict").value("IMPROVES"))
                .andExpect(jsonPath("$.suggestion.speedup").value(10.0))
                .andExpect(jsonPath("$.suggestion.lastVerificationId").value(id))
                .andExpect(jsonPath("$.suggestion.runningVerificationId").isEmpty())
                .andExpect(jsonPath("$.suggestion.history.length()").value(2))
                .andExpect(jsonPath("$.suggestion.history[0].oldStatus").isEmpty())
                .andExpect(jsonPath("$.suggestion.history[0].newStatus").value("UNVERIFIED"))
                .andExpect(jsonPath("$.suggestion.history[1].oldStatus").value("UNVERIFIED"))
                .andExpect(jsonPath("$.suggestion.history[1].newStatus").value("VERIFIED"));

        // the worker publishes the completion; the API evicts the cached options
        KafkaRecords.send(Topics.VERIFICATION_COMPLETED, Long.toString(project), json.writeValueAsString(
                VerificationCompleted.of(java.time.Instant.now(), project, id, VerificationStatus.DONE)));
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(
                caches.getCache(CacheConfig.RECORDED_REQUESTS).get(suggestion.recommendationId())).isNull());
    }

    @Test
    void aQueryOfABackgroundJobCanBeVerifiedAndTheResultNamesTheSavingPerRun() throws Exception {
        // the main finding is on an endpoint without recorded executions; the job sends the same statement
        Suggestion index = fixtures.suggestion(project, "select i.id from invoices i where i.state = ?");
        fixtures.backgroundRuns(index, "JOB InvoiceJob.sendPending", 4, Duration.ofHours(30));

        mvc.perform(start(index.recommendationId(), body(snapshot, "GET /owners|24h", 10), developer,
                        PlatformRole.DEVELOPER))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("NO_WORKLOAD"));
        long id = read(mvc.perform(start(index.recommendationId(), body(snapshot, "GET /owners|7d", 10), developer,
                        PlatformRole.DEVELOPER))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();
        fixtures.claim(id);
        fixtures.finish(id, 10);

        // 2 executions of 9 ms per run, ratio 0.1
        mvc.perform(get("/api/v1/verifications/{id}/result", id)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workload").value("Recorded executions of the query, last 7 days"))
                .andExpect(jsonPath("$.saving.endpoint").value("JOB InvoiceJob.sendPending"))
                .andExpect(jsonPath("$.saving.unit").value("RUN"))
                .andExpect(jsonPath("$.saving.savedMs").value(org.hamcrest.Matchers.closeTo(16.2, 0.001)))
                .andExpect(jsonPath("$.saving.databaseMs").value(24.0));
    }

    @Test
    void aCompletionEventEvictsOnlyTheOptionsOfItsOwnSuggestion() throws Exception {
        Suggestion other = fixtures.suggestion(project, "select o.id from owners o where o.city like ?");
        fixtures.requests(other, 3, Duration.ofHours(1));
        for (Suggestion s : List.of(suggestion, other)) {
            mvc.perform(get("/api/v1/suggestions/{id}/verification-options", s.recommendationId())
                    .with(SignedIn.as(developer, PlatformRole.DEVELOPER))).andExpect(status().isOk());
        }
        long otherRun = fixtures.queuedVerification(other, snapshot, developer);

        // Kafka delivers at least once, and the consumer group is rebalanced whenever a test context is paused or
        // resumed: a completion of another suggestion's verification (or a redelivered one) must not touch this entry
        KafkaRecords.send(Topics.VERIFICATION_COMPLETED, Long.toString(project), json.writeValueAsString(
                VerificationCompleted.of(java.time.Instant.now(), project, otherRun, VerificationStatus.CANCELLED)));
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(
                caches.getCache(CacheConfig.RECORDED_REQUESTS).get(other.recommendationId())).isNull());
        assertThat(caches.getCache(CacheConfig.RECORDED_REQUESTS).get(suggestion.recommendationId()))
                .as("options of the suggestion whose verification did not complete").isNotNull();
    }

    @Test
    void anUnreadableCompletionEventGoesToTheDeadLetterTopic() {
        Map<TopicPartition, Long> mark = KafkaRecords.mark(Topics.deadLetter(Topics.VERIFICATION_COMPLETED));
        String garbage = "not an event " + PlatformFixtures.unique();

        KafkaRecords.send(Topics.VERIFICATION_COMPLETED, Long.toString(project), garbage);

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(KafkaRecords.after(
                        Topics.deadLetter(Topics.VERIFICATION_COMPLETED), mark, 1, Duration.ofSeconds(2)))
                .extracting(ConsumerRecord::value).contains(garbage));
    }
}
