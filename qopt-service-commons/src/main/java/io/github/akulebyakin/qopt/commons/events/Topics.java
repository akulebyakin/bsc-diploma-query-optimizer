package io.github.akulebyakin.qopt.commons.events;

import java.util.List;

/**
 * Kafka topic names (ADR 0018, architecture section 9). Record key is the project ID; a record that fails after the
 * bounded retries goes to the topic name plus {@link #DEAD_LETTER_SUFFIX}.
 */
public final class Topics {

    /** Producer: ingest. Consumer: worker (automatic analysis). */
    public static final String INGEST_BATCH_RECEIVED = "qopt.ingest.batch-received";
    /** Producer: api. Consumer: worker (analysis on demand). */
    public static final String ANALYSIS_REQUESTED = "qopt.analysis.requested";
    /** Producer: worker. Consumer: api (cache eviction). */
    public static final String ANALYSIS_COMPLETED = "qopt.analysis.completed";
    /** Producer: api. Consumer: worker (runs a queued verification). */
    public static final String VERIFICATION_REQUESTED = "qopt.verification.requested";
    /** Producer: worker. Consumer: api (cache eviction). */
    public static final String VERIFICATION_COMPLETED = "qopt.verification.completed";
    /** Producer: api. Consumer: ingest (evicts the key cache). */
    public static final String PROJECT_KEY_ROTATED = "qopt.project.key-rotated";

    /** Suffix of the dead-letter topic of every topic (Spring Kafka default naming). */
    public static final String DEAD_LETTER_SUFFIX = ".DLT";

    /** All topics, for creating them at start-up. */
    public static final List<String> ALL = List.of(INGEST_BATCH_RECEIVED, ANALYSIS_REQUESTED, ANALYSIS_COMPLETED,
            VERIFICATION_REQUESTED, VERIFICATION_COMPLETED, PROJECT_KEY_ROTATED);

    private Topics() {
    }

    /** Name of the dead-letter topic of {@code topic}. */
    public static String deadLetter(String topic) {
        if (!ALL.contains(topic)) {
            throw new IllegalArgumentException("unknown topic: " + topic);
        }
        return topic + DEAD_LETTER_SUFFIX;
    }
}
