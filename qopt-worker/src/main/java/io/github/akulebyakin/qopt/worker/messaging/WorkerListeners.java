package io.github.akulebyakin.qopt.worker.messaging;

import io.github.akulebyakin.qopt.commons.events.AnalysisRequested;
import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.events.VerificationRequested;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisTrigger;
import io.github.akulebyakin.qopt.worker.verification.VerificationWorker;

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
 */
@Component
class WorkerListeners {

    private static final Logger log = LoggerFactory.getLogger(WorkerListeners.class);

    private final EventCodec codec;
    private final ObjectProvider<VerificationWorker> verifications;
    private final AnalysisTrigger analyses;

    WorkerListeners(EventCodec codec, ObjectProvider<VerificationWorker> verifications, AnalysisTrigger analyses) {
        this.codec = codec;
        this.verifications = verifications;
        this.analyses = analyses;
    }

    @KafkaListener(id = "qopt-worker-verification-requested", idIsGroup = false,
            topics = Topics.VERIFICATION_REQUESTED,
            autoStartup = "${qopt.worker.kafka.listeners-enabled:true}")
    void verificationRequested(ConsumerRecord<String, String> record) {
        VerificationRequested event = codec.decode(record.value(), VerificationRequested.class);
        VerificationWorker worker = verifications.getIfAvailable();
        if (worker == null) {
            // qopt.verification.worker.enabled=false: the job stays QUEUED for a worker that runs verifications
            log.info("Verification {} requested, but this worker does not run verifications", event.verificationId());
            return;
        }
        worker.run(event.verificationId());
    }

    @KafkaListener(id = "qopt-worker-analysis-requested", idIsGroup = false,
            topics = Topics.ANALYSIS_REQUESTED,
            autoStartup = "${qopt.worker.kafka.listeners-enabled:true}")
    void analysisRequested(ConsumerRecord<String, String> record) {
        AnalysisRequested event = codec.decode(record.value(), AnalysisRequested.class);
        analyses.runRequested(event.projectId());
    }

    @KafkaListener(id = "qopt-worker-batch-received", idIsGroup = false,
            topics = Topics.INGEST_BATCH_RECEIVED,
            autoStartup = "${qopt.worker.kafka.listeners-enabled:true}")
    void batchReceived(ConsumerRecord<String, String> record) {
        IngestBatchReceived event = codec.decode(record.value(), IngestBatchReceived.class);
        analyses.runAutomatic(event.projectId());
    }
}
