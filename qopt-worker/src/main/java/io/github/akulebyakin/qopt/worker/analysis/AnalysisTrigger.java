package io.github.akulebyakin.qopt.worker.analysis;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Starts analyses for the worker's events (ADR 0018):
 * <ul>
 *   <li>{@link #runRequested(long)}: on demand, always;</li>
 *   <li>{@link #runAutomatic(long)}: after new data, only when the project's latest batch is newer than the start of
 *       its latest analysis and that analysis started at least {@code qopt.analysis.min-interval} ago. Both times are
 *       read from {@code ingest_batch} and {@code analysis_run}; no state is kept in the worker, so a duplicate or
 *       late event finds nothing to do.</li>
 * </ul>
 * One analysis at a time in this process: each one may restore a database copy into its own container.
 */
@Component
public class AnalysisTrigger {

    private static final Logger log = LoggerFactory.getLogger(AnalysisTrigger.class);

    private final AnalysisService service;
    private final AnalysisRepository repository;
    private final List<AnalysisObserver> observers;
    private final Duration minInterval;
    private final ReentrantLock oneAnalysisAtATime = new ReentrantLock();

    AnalysisTrigger(AnalysisService service, AnalysisRepository repository, List<AnalysisObserver> observers,
                    @Value("${qopt.analysis.min-interval:5m}") Duration minInterval) {
        this.service = service;
        this.repository = repository;
        this.observers = List.copyOf(observers);
        this.minInterval = Objects.requireNonNull(minInterval, "minInterval");
        if (minInterval.isNegative()) {
            throw new IllegalArgumentException("qopt.analysis.min-interval must not be negative");
        }
    }

    /** Runs an analysis of the project; empty if the project does not exist. */
    public Optional<AnalysisRun> runRequested(long projectId) {
        oneAnalysisAtATime.lock();
        try {
            return run(projectId, AnalysisObserver.Trigger.REQUESTED);
        } finally {
            oneAnalysisAtATime.unlock();
        }
    }

    /** Runs an analysis if the min-interval rule allows it; empty if it does not or the project does not exist. */
    public Optional<AnalysisRun> runAutomatic(long projectId) {
        oneAnalysisAtATime.lock();
        try {
            if (!repository.automaticAnalysisDue(projectId, minInterval)) {
                log.info("Automatic analysis of project {} not due (min-interval {})", projectId, minInterval);
                return Optional.empty();
            }
            return run(projectId, AnalysisObserver.Trigger.AUTOMATIC);
        } finally {
            oneAnalysisAtATime.unlock();
        }
    }

    private Optional<AnalysisRun> run(long projectId, AnalysisObserver.Trigger trigger) {
        long started = System.nanoTime();
        Optional<AnalysisRun> run = service.analyze(projectId);
        if (run.isEmpty()) {
            log.info("Analysis of project {} skipped: unknown project", projectId);
            return run;
        }
        AnalysisObserver.Finished finished = new AnalysisObserver.Finished(projectId, run.get().id(), trigger,
                Duration.ofNanos(System.nanoTime() - started));
        for (AnalysisObserver observer : observers) {
            try {
                observer.finished(finished);
            } catch (RuntimeException e) {
                log.warn("Observer {} failed for analysis run {}: {}", observer.getClass().getSimpleName(),
                        finished.analysisRunId(), e.getMessage());
            }
        }
        return run;
    }
}
