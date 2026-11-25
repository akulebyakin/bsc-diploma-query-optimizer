package io.github.akulebyakin.qopt.commons.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

class EventsTest {

    private static final Instant AT = Instant.parse("2026-11-25T10:15:30Z");
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    /** One factory per event type, so that the envelope rules are checked for every record. */
    static Stream<Arguments> envelopes() {
        return Stream.of(
                envelope(Topics.INGEST_BATCH_RECEIVED, e -> new IngestBatchReceived(e.id, e.version, e.at, e.project, 7)),
                envelope(Topics.ANALYSIS_REQUESTED, e -> new AnalysisRequested(e.id, e.version, e.at, e.project)),
                envelope(Topics.ANALYSIS_COMPLETED, e -> new AnalysisCompleted(e.id, e.version, e.at, e.project, 7)),
                envelope(Topics.VERIFICATION_REQUESTED,
                        e -> new VerificationRequested(e.id, e.version, e.at, e.project, 7)),
                envelope(Topics.VERIFICATION_COMPLETED,
                        e -> new VerificationCompleted(e.id, e.version, e.at, e.project, 7, VerificationStatus.DONE)),
                envelope(Topics.PROJECT_KEY_ROTATED, e -> new ProjectKeyRotated(e.id, e.version, e.at, e.project)));
    }

    private record Envelope(UUID id, int version, Instant at, long project) {
    }

    private static Arguments envelope(String topic, Function<Envelope, QoptEvent> factory) {
        return Arguments.of(topic, factory);
    }

    @ParameterizedTest
    @MethodSource("envelopes")
    void validEnvelopeIsKeptAndNamesItsTopic(String topic, Function<Envelope, QoptEvent> factory) {
        QoptEvent event = factory.apply(new Envelope(ID, 1, AT, 42));
        assertThat(event.eventId()).isEqualTo(ID);
        assertThat(event.schemaVersion()).isEqualTo(1);
        assertThat(event.occurredAt()).isEqualTo(AT);
        assertThat(event.projectId()).isEqualTo(42);
        assertThat(event.topic()).isEqualTo(topic);
    }

    @ParameterizedTest
    @MethodSource("envelopes")
    void missingEventIdIsRejected(String topic, Function<Envelope, QoptEvent> factory) {
        assertThatThrownBy(() -> factory.apply(new Envelope(null, 1, AT, 42)))
                .isInstanceOf(NullPointerException.class).hasMessage("eventId");
    }

    @ParameterizedTest
    @MethodSource("envelopes")
    void missingTimeIsRejected(String topic, Function<Envelope, QoptEvent> factory) {
        assertThatThrownBy(() -> factory.apply(new Envelope(ID, 1, null, 42)))
                .isInstanceOf(NullPointerException.class).hasMessage("occurredAt");
    }

    @ParameterizedTest
    @MethodSource("envelopes")
    void schemaVersionBelowOneIsRejected(String topic, Function<Envelope, QoptEvent> factory) {
        assertThatThrownBy(() -> factory.apply(new Envelope(ID, 0, AT, 42)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("schemaVersion");
    }

    @ParameterizedTest
    @MethodSource("envelopes")
    void projectIdMustBePositive(String topic, Function<Envelope, QoptEvent> factory) {
        assertThatThrownBy(() -> factory.apply(new Envelope(ID, 1, AT, 0)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("projectId");
    }

    @Test
    void referencedRowIdsMustBePositive() {
        assertThatThrownBy(() -> new IngestBatchReceived(ID, 1, AT, 42, 0)).hasMessageContaining("batchId");
        assertThatThrownBy(() -> new AnalysisCompleted(ID, 1, AT, 42, -1)).hasMessageContaining("analysisRunId");
        assertThatThrownBy(() -> new VerificationRequested(ID, 1, AT, 42, 0)).hasMessageContaining("verificationId");
        assertThatThrownBy(() -> new VerificationCompleted(ID, 1, AT, 42, 0, VerificationStatus.DONE))
                .hasMessageContaining("verificationId");
    }

    @Test
    void completedVerificationNeedsAStatus() {
        assertThatThrownBy(() -> new VerificationCompleted(ID, 1, AT, 42, 7, null))
                .isInstanceOf(NullPointerException.class).hasMessage("status");
    }

    @ParameterizedTest
    @EnumSource(value = VerificationStatus.class, names = {"QUEUED", "RUNNING"})
    void completedVerificationRejectsAStatusThatIsNotFinal(VerificationStatus status) {
        assertThatThrownBy(() -> new VerificationCompleted(ID, 1, AT, 42, 7, status))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(status.name());
    }

    @ParameterizedTest
    @EnumSource(value = VerificationStatus.class, names = {"QUEUED", "RUNNING"}, mode = EnumSource.Mode.EXCLUDE)
    void completedVerificationAcceptsEveryFinalStatus(VerificationStatus status) {
        assertThat(new VerificationCompleted(ID, 1, AT, 42, 7, status).status()).isEqualTo(status);
    }

    @Test
    void factoriesUseTheCurrentSchemaVersionAndAFreshId() {
        List<QoptEvent> events = List.of(
                IngestBatchReceived.of(AT, 42, 7),
                AnalysisRequested.of(AT, 42),
                AnalysisCompleted.of(AT, 42, 7),
                VerificationRequested.of(AT, 42, 7),
                VerificationCompleted.of(AT, 42, 7, VerificationStatus.FAILED),
                ProjectKeyRotated.of(AT, 42));
        assertThat(events).allSatisfy(e -> {
            assertThat(e.schemaVersion()).isEqualTo(QoptEvent.CURRENT_SCHEMA_VERSION);
            assertThat(e.occurredAt()).isEqualTo(AT);
            assertThat(e.projectId()).isEqualTo(42);
        });
        assertThat(events.stream().map(QoptEvent::eventId).distinct()).hasSize(events.size());
        assertThat(events.stream().map(QoptEvent::topic)).containsExactlyElementsOf(Topics.ALL);
    }

    @Test
    void factoriesKeepThePayload() {
        assertThat(IngestBatchReceived.of(AT, 42, 7).batchId()).isEqualTo(7);
        assertThat(AnalysisCompleted.of(AT, 42, 8).analysisRunId()).isEqualTo(8);
        assertThat(VerificationRequested.of(AT, 42, 9).verificationId()).isEqualTo(9);
        VerificationCompleted completed = VerificationCompleted.of(AT, 42, 10, VerificationStatus.REFUSED);
        assertThat(completed.verificationId()).isEqualTo(10);
        assertThat(completed.status()).isEqualTo(VerificationStatus.REFUSED);
    }
}
