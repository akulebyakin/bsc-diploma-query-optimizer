package io.github.akulebyakin.qopt.worker.verification;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.worker.FatalErrors;
import io.github.akulebyakin.qopt.worker.copy.SnapshotFolder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The verification job (US4.1, ADR 0005, ADR 0012 as amended by ADR 0018). A job is started in two ways:
 * <ul>
 *   <li>{@link #run(long)} for the {@code verification.requested} event: claims exactly that job if it is still QUEUED
 *       ({@code SKIP LOCKED}), so a duplicate event, or an event for a job the sweep already took, does nothing;</li>
 *   <li>{@link #poll()}, the fallback sweep: claims QUEUED jobs that are older than
 *       {@code qopt.verification.worker.min-age} (0 = any queued job), so a lost event delays a job but never loses
 *       it.</li>
 * </ul>
 * The replay runs outside any database transaction on the {@link ReplayThread}; the job ends DONE with runs and
 * verdict, REFUSED (cannot be replayed) or FAILED (exception or {@link Error} during the run; a fatal error in the
 * sense of {@link FatalErrors} is thrown on after the job is ended), with a reason of at most
 * {@value #MAX_REASON_LENGTH} characters. A job that stayed RUNNING because its worker stopped is ended as FAILED by the
 * next sweep of any worker (ADR 0103). One job at a time in this process. Switched off with
 * {@code qopt.verification.worker.enabled=false}.
 */
@Component
@ConditionalOnProperty(name = "qopt.verification.worker.enabled", havingValue = "true", matchIfMissing = true)
public class VerificationWorker {

    static final int MAX_REASON_LENGTH = 500;
    static final String ABANDONED = "the worker was stopped while the verification ran";
    /** Between the claim and the lease of a job; far longer than that takes. */
    static final Duration LEASE_GRACE = Duration.ofSeconds(30);

    private static final Logger log = LoggerFactory.getLogger(VerificationWorker.class);

    private final VerificationRepository verifications;
    private final ReplaySpecs specs;
    private final SnapshotFolder folder;
    private final ReplayRunner runner;
    private final ReplayThread replayThread;
    private final List<VerificationObserver> observers;
    private final Duration minAge;
    private final ReentrantLock oneJobAtATime = new ReentrantLock();
    private volatile Long currentJob;

    @Autowired
    VerificationWorker(VerificationRepository verifications, ReplaySpecs specs, SnapshotFolder folder,
                       ReplayRunner runner, ReplayThread replayThread, List<VerificationObserver> observers,
                       @Value("${qopt.verification.worker.min-age:0s}") Duration minAge) {
        this.verifications = verifications;
        this.specs = specs;
        this.folder = folder;
        this.runner = runner;
        this.replayThread = replayThread;
        this.observers = List.copyOf(observers);
        this.minAge = Objects.requireNonNull(minAge, "minAge");
        if (minAge.isNegative()) {
            throw new IllegalArgumentException("qopt.verification.worker.min-age must not be negative");
        }
    }

    /** The sweep: ends jobs whose worker is gone, then works through the queue until no claimable job is left. */
    @Scheduled(fixedDelayString = "${qopt.verification.worker.poll-interval:5s}",
            initialDelayString = "${qopt.verification.worker.poll-interval:5s}")
    void poll() {
        endAbandonedJobs();
        while (runOnce()) {
            // next job
        }
    }

    private void endAbandonedJobs() {
        try {
            for (VerificationRepository.Abandoned job : verifications.failAbandoned(LEASE_GRACE, currentJob, ABANDONED)) {
                log.warn("Verification {} failed: {}", job.id(), ABANDONED);
                notifyObservers(new VerificationObserver.Finished(job.id(), job.projectId(), VerificationStatus.FAILED,
                        null, job.duration()));
            }
        } catch (RuntimeException e) {
            // the queue goes on; the next sweep tries again
            log.warn("Abandoned verifications could not be ended: {}", e.getMessage());
        }
    }

    /** Claims and runs the oldest claimable job; false when there is none. */
    boolean runOnce() {
        oneJobAtATime.lock();
        try {
            Optional<VerificationRepository.Claimed> claimed = verifications.claimNext(minAge);
            claimed.ifPresent(this::execute);
            return claimed.isPresent();
        } finally {
            oneJobAtATime.unlock();
        }
    }

    /**
     * Runs the given job if it is still QUEUED.
     *
     * @return the final status, or empty when the job was not claimable (unknown, already claimed or finished)
     */
    public Optional<VerificationStatus> run(long verificationId) {
        oneJobAtATime.lock();
        try {
            Optional<VerificationRepository.Claimed> claimed = verifications.claim(verificationId);
            if (claimed.isEmpty()) {
                log.info("Verification {} is not queued any more; nothing to do", verificationId);
                return Optional.empty();
            }
            return Optional.of(execute(claimed.get()));
        } finally {
            oneJobAtATime.unlock();
        }
    }

    private VerificationStatus execute(VerificationRepository.Claimed job) {
        long id = job.id();
        long started = System.nanoTime();
        VerificationStatus status;
        VerdictCode verdict = null;
        currentJob = id;
        try (VerificationRepository.Lease _ = verifications.lease(id)) {
            ReplaySpec spec = specs.load(id);
            Path file = copyOf(id, spec);
            VerificationResult result = replayThread.call(
                    () -> runner.run(spec, file, new StoredProgress(verifications, id, System::nanoTime)));
            verifications.storeResult(id, result, VerificationRepository.batchFormOf(result), spec);
            status = VerificationStatus.DONE;
            verdict = verdictCode(result);
            log.info("Verification {} done", id);
        } catch (ReplayRefusedException e) {
            log.info("Verification {} refused: {}", id, e.getMessage());
            status = end(() -> verifications.refuse(id, shorten(e.getMessage())), id, VerificationStatus.REFUSED);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Verification {} interrupted", id);
            status = end(() -> verifications.fail(id, reason(e)), id, VerificationStatus.FAILED);
        } catch (Exception e) {
            log.warn("Verification {} failed", id, e);
            status = end(() -> verifications.fail(id, reason(e)), id, VerificationStatus.FAILED);
        } catch (Error e) {
            // NoClassDefFoundError, StackOverflowError, ...: this job fails, the worker goes on (FatalErrors)
            log.error("Verification {} failed with an error", id, e);
            status = end(() -> verifications.fail(id, reason(e)), id, VerificationStatus.FAILED);
            if (FatalErrors.isFatal(e)) {
                // the job is ended if the database still answers, so it does not stay RUNNING; then the error goes on
                throw e;
            }
        } finally {
            currentJob = null;
        }
        if (status != null) {
            notifyObservers(new VerificationObserver.Finished(id, job.projectId(), status, verdict,
                    Duration.ofNanos(System.nanoTime() - started)));
        }
        return status;
    }

    private static VerdictCode verdictCode(VerificationResult result) {
        if (result == null || result.verdict() == null || result.verdict().verdict() == null) {
            return null;
        }
        try {
            return VerdictCode.valueOf(result.verdict().verdict().name());
        } catch (IllegalArgumentException e) {
            return null; // a code the reference enum does not know; the stored verdict stays the source of truth
        }
    }

    private void notifyObservers(VerificationObserver.Finished finished) {
        for (VerificationObserver observer : observers) {
            try {
                observer.finished(finished);
            } catch (RuntimeException e) {
                log.warn("Observer {} failed for verification {}: {}", observer.getClass().getSimpleName(),
                        finished.verificationId(), e.getMessage());
            }
        }
    }

    /** Ends the job; null when it was ended elsewhere (e.g. cancelled), so nobody is told about a status it lacks. */
    private static VerificationStatus end(Runnable action, long id, VerificationStatus status) {
        try {
            action.run();
            return status;
        } catch (RuntimeException e) {
            // the job was ended elsewhere (e.g. cancelled); the worker goes on with the queue
            log.warn("Verification {} could not be ended: {}", id, e.getMessage());
            return null;
        }
    }

    static String reason(Throwable e) {
        Objects.requireNonNull(e);
        String type = e.getClass().getSimpleName();
        return shorten(e.getMessage() == null ? type : type + ": " + e.getMessage());
    }

    /** The dump of the job's database copy: an uploaded file (ADR 0078) or a file of the server folder (ADR 0010). */
    private Path copyOf(long verificationId, ReplaySpec spec) {
        Optional<String> uploaded = specs.uploadedFile(verificationId);
        if (uploaded.isPresent()) {
            Path file = folder.uploads().orElseThrow(() -> new ReplayRefusedException(
                    "no folder for uploaded database copies is set on the server (QOPT_SNAPSHOT_UPLOAD_DIR)"))
                    .resolve(uploaded.get());
            if (!Files.isRegularFile(file)) {
                throw new ReplayRefusedException("database copy file not found: " + spec.snapshotFile());
            }
            return file;
        }
        return folder.folder().orElseThrow(() -> new ReplayRefusedException(
                "no folder for database copies is set on the server (QOPT_SNAPSHOT_DIR)"))
                .resolve(spec.snapshotFile());
    }

    private static String shorten(String text) {
        String value = text == null || text.isBlank() ? "no reason given" : text.strip();
        return value.length() <= MAX_REASON_LENGTH ? value : value.substring(0, MAX_REASON_LENGTH - 3) + "...";
    }
}
