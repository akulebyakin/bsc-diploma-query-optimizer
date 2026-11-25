package io.github.akulebyakin.qopt.worker.analysis;

import java.time.Duration;
import java.util.Objects;

/**
 * Told when the worker stored an analysis run: the worker's metrics and the publisher of {@code AnalysisCompleted}
 * implement it. Called after the run was committed; an observer that fails is logged and changes nothing.
 */
public interface AnalysisObserver {

    void finished(Finished analysis);

    /** What started an analysis. */
    enum Trigger {
        /** {@code analysis.requested}: on demand (experiment scripts through the API). */
        REQUESTED,
        /** {@code ingest.batch-received}: new data, at most once per {@code qopt.analysis.min-interval}. */
        AUTOMATIC
    }

    /** A stored analysis run; {@code duration} covers the restore of the copy, detection and storage. */
    record Finished(long projectId, long analysisRunId, Trigger trigger, Duration duration) {

        public Finished {
            Objects.requireNonNull(trigger, "trigger");
            Objects.requireNonNull(duration, "duration");
        }
    }
}
