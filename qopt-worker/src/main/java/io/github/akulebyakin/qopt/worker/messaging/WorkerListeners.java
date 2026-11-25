package io.github.akulebyakin.qopt.worker.messaging;

import java.util.List;

import io.github.akulebyakin.qopt.commons.events.AnalysisRequested;
import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.events.VerificationRequested;
import io.github.akulebyakin.qopt.worker.FatalErrors;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisTrigger;
import io.github.akulebyakin.qopt.worker.verification.VerificationWorker;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * The worker's Kafka listeners (ADR 0018). Every handler is idempotent: the database decides whether there is anything
 * to do (a QUEUED job to claim, an analysis that is due), so a redelivered or duplicate record does nothing.
 * {@code max.poll.records=1} and a poll interval longer than the longest replay ({@code qopt-worker.yml}) keep a
 * consumer in its group while it works.
 * <p>
 * One record never stops a listener: Spring Kafka's error handler handles exceptions only, and an {@link Error} that
 * reaches the container stops it for good. Each handler therefore contains an error that is not fatal in the sense of
 * {@link FatalErrors}: it is logged, counted in {@value #ERRORS} (tag {@code listener}) and rethrown as a
 * {@link ListenerErrorException}, which sends the record to its dead-letter topic; the container goes on with the next
 * record. A verification normally never gets here, because {@link VerificationWorker} already ends the job as FAILED.
 * Fatal errors are not contained.
 */
@Component
class WorkerListeners {

    static final String VERIFICATION_REQUESTED = "qopt-worker-verification-requested";
    static final String ANALYSIS_REQUESTED = "qopt-worker-analysis-requested";
    static final String BATCH_RECEIVED = "qopt-worker-batch-received";
    static final List<String> IDS = List.of(VERIFICATION_REQUESTED, ANALYSIS_REQUESTED, BATCH_RECEIVED);

    /** Records whose handling threw a contained {@link Error}; Prometheus {@code qopt_worker_listener_errors_total}. */
    static final String ERRORS = "qopt.worker.listener.errors";

    private static final Logger log = LoggerFactory.getLogger(WorkerListeners.class);

    private final EventCodec codec;
    private final ObjectProvider<VerificationWorker> verifications;
    private final AnalysisTrigger analyses;
    private final MeterRegistry meters;

    WorkerListeners(EventCodec codec, ObjectProvider<VerificationWorker> verifications, AnalysisTrigger analyses,
                    MeterRegistry meters) {
        this.codec = codec;
        this.verifications = verifications;
        this.analyses = analyses;
        this.meters = meters;
        // every series at start-up with value 0 (B14), so that increase() sees the first error
        IDS.forEach(this::errors);
    }

    @KafkaListener(id = VERIFICATION_REQUESTED, idIsGroup = false,
            topics = Topics.VERIFICATION_REQUESTED,
            autoStartup = "${qopt.worker.kafka.listeners-enabled:true}")
    void verificationRequested(ConsumerRecord<String, String> record) {
        contained(VERIFICATION_REQUESTED, record, () -> {
            VerificationRequested event = codec.decode(record.value(), VerificationRequested.class);
            VerificationWorker worker = verifications.getIfAvailable();
            if (worker == null) {
                // qopt.verification.worker.enabled=false: the job stays QUEUED for a worker that runs verifications
                log.info("Verification {} requested, but this worker does not run verifications",
                        event.verificationId());
                return;
            }
            worker.run(event.verificationId());
        });
    }

    @KafkaListener(id = ANALYSIS_REQUESTED, idIsGroup = false,
            topics = Topics.ANALYSIS_REQUESTED,
            autoStartup = "${qopt.worker.kafka.listeners-enabled:true}")
    void analysisRequested(ConsumerRecord<String, String> record) {
        contained(ANALYSIS_REQUESTED, record, () -> {
            AnalysisRequested event = codec.decode(record.value(), AnalysisRequested.class);
            analyses.runRequested(event.projectId());
        });
    }

    @KafkaListener(id = BATCH_RECEIVED, idIsGroup = false,
            topics = Topics.INGEST_BATCH_RECEIVED,
            autoStartup = "${qopt.worker.kafka.listeners-enabled:true}")
    void batchReceived(ConsumerRecord<String, String> record) {
        contained(BATCH_RECEIVED, record, () -> {
            IngestBatchReceived event = codec.decode(record.value(), IngestBatchReceived.class);
            analyses.runAutomatic(event.projectId());
        });
    }

    /** Runs the handler; a contained error becomes a {@link ListenerErrorException} (see the class comment). */
    private void contained(String listener, ConsumerRecord<String, String> record, Runnable handler) {
        try {
            handler.run();
        } catch (Error e) {
            if (FatalErrors.isFatal(e)) {
                throw e;
            }
            errors(listener).increment();
            String where = record.topic() + "-" + record.partition() + "@" + record.offset();
            log.error("Listener {} failed on record {} (key {}) with an error; the record goes to the dead-letter "
                    + "topic and the listener goes on", listener, where, record.key(), e);
            throw new ListenerErrorException("listener " + listener + " failed on record " + where + ": " + e, e);
        }
    }

    private Counter errors(String listener) {
        return Counter.builder(ERRORS)
                .description("Kafka records whose handling threw an Error that the listener contained")
                .tag("listener", listener)
                .register(meters);
    }
}
