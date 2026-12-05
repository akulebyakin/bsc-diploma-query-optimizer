package io.github.akulebyakin.qopt.api.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import io.github.akulebyakin.qopt.api.live.service.LiveIngestListener;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.KafkaRecords;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures.Suggestion;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Live ingest telemetry end to end inside the API: a batch stored in the database and announced on
 * {@code qopt.ingest.batch-received} reaches an open Server-Sent Events stream as a {@code batch} event; the stream
 * needs a sign-in and a known project; the payload carries counts and times only.
 */
class LiveIngestApiIT extends AbstractApiIT {

    static final Duration TIMEOUT = Duration.ofSeconds(30);
    static final String SQL = "select o.id from owners o where o.email = ?";

    @Autowired
    JsonMapper json;

    @Autowired
    KafkaListenerEndpointRegistry listeners;

    final PlatformFixtures fixtures = new PlatformFixtures();
    long developer;
    long project;

    @BeforeEach
    void setUp() {
        developer = fixtures.user("Dana Developer", PlatformRole.DEVELOPER);
        project = fixtures.project();
    }

    @Test
    void theStreamNeedsASignIn() throws Exception {
        mvc.perform(get("/api/v1/projects/{id}/live/stream", project).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized())
                .andExpect(request().asyncNotStarted());
        mvc.perform(get("/api/v1/projects/{id}/live", project).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anUnknownProjectHasNoStream() throws Exception {
        mvc.perform(get("/api/v1/projects/{id}/live/stream", 987_654_321L).accept(MediaType.TEXT_EVENT_STREAM)
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound())
                .andExpect(request().asyncNotStarted());
        mvc.perform(get("/api/v1/projects/{id}/live", 987_654_321L).with(SignedIn.as(developer,
                        PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound());
    }

    @Test
    void theSnapshotCountsTheStoredBatches() throws Exception {
        long batch = storeBatch(3);

        mvc.perform(get("/api/v1/projects/{id}/live", project).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value(project))
                .andExpect(jsonPath("$.totalStatements").value(3))
                .andExpect(jsonPath("$.totalBatches").value(1))
                .andExpect(jsonPath("$.endpoints").value(1))
                .andExpect(jsonPath("$.lastBatchId").value(batch))
                .andExpect(jsonPath("$.lastMinute.batches").value(1))
                .andExpect(jsonPath("$.lastMinute.statements").value(3))
                .andExpect(jsonPath("$.lastMinute.statementsPerSecond").value(0.05))
                .andExpect(jsonPath("$.lastFiveMinutes.statements").value(3));
    }

    @Test
    void aStoredBatchReachesTheOpenStream() throws Exception {
        waitForTheLiveListener();
        MvcResult stream = mvc.perform(get("/api/v1/projects/{id}/live/stream", project)
                        .accept(MediaType.TEXT_EVENT_STREAM).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(request().asyncStarted())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();
        assertThat(body(stream)).contains("event:snapshot").contains("\"totalStatements\":0");

        long batch = storeBatch(2);
        String event = json.writeValueAsString(IngestBatchReceived.of(Instant.now(), project, batch));

        // a new group starts at the end of the topic once its position is set; a record sent in between is missed,
        // so the (idempotent) event is sent again until the stream shows it
        await().atMost(TIMEOUT).pollInterval(Duration.ofSeconds(3)).untilAsserted(() -> {
            if (!body(stream).contains("event:batch")) {
                KafkaRecords.send(Topics.INGEST_BATCH_RECEIVED, Long.toString(project), event);
            }
            assertThat(body(stream)).contains("event:batch").contains("\"lastBatchId\":" + batch)
                    .contains("\"totalStatements\":2");
        });
        String events = body(stream);
        assertThat(events).as("no SQL text, parameters or keys on the wire")
                .doesNotContain("owners").doesNotContain("select").doesNotContain("token")
                .doesNotContain("@example.org").doesNotContain("params");
        assertThat(stream.getResponse().getHeader("Cache-Control")).contains("no-cache");
        assertThat(stream.getResponse().getHeader("X-Accel-Buffering")).isEqualTo("no");
    }

    @Test
    void theLiveListenerHasItsOwnConsumerGroup() {
        MessageListenerContainer container = listeners.getListenerContainer("qopt-api-live-ingest");
        assertThat(container).isNotNull();
        assertThat(container.getGroupId()).isEqualTo(LiveIngestListener.GROUP).isNotEqualTo("qopt-worker")
                .isNotEqualTo("qopt-api");
    }

    private void waitForTheLiveListener() {
        MessageListenerContainer container = listeners.getListenerContainer("qopt-api-live-ingest");
        await().atMost(TIMEOUT).until(() -> container.getAssignedPartitions() != null
                && !container.getAssignedPartitions().isEmpty());
    }

    private static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString();
    }

    /** A batch of {@code statements} executions of one statement on one endpoint, as the ingest service stores it. */
    private long storeBatch(int statements) {
        Suggestion statement = fixtures.suggestion(project, SQL);
        var admin = fixtures.admin();
        long batch = admin.queryForObject("""
                INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name,
                                          collector_version, dropped_events, statement_count)
                VALUES (?, now(), now(), 1, 'petclinic', '0.1.0', 0, ?) RETURNING id""", Long.class, project,
                statements);
        admin.update("""
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, request_id,
                                             started_at, duration_ns, params, batch_size, success)
                SELECT ?, ?, ?, ?, 'req-' || g, now(), 1000000, '[]'::jsonb, 1, true
                  FROM generate_series(1, ?) AS g""", project, batch, statement.statementTextId(),
                statement.endpointId(), statements);
        return batch;
    }
}
