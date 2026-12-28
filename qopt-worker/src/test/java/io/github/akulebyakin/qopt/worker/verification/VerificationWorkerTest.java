package io.github.akulebyakin.qopt.worker.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.worker.copy.SnapshotFolder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/**
 * The verification worker without a database or Docker (issue #119): the repository, the spec loader, the folder of
 * copies and the replay are its boundaries and are mocked. Each test builds its own mocks.
 */
class VerificationWorkerTest {

    private static final VerificationRepository.Claimed JOB =
            new VerificationRepository.Claimed(41, 1, 7, 3, 12, 3, 99L, 98L);

    private static ReplaySpec indexSpec() {
        return new ReplaySpec(41, "CREATE_INDEX", "CREATE INDEX i ON owners (last_name)",
                "select o.id from owners o where o.last_name like ?",
                List.of(new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_8, false, true)),
                "shop.dump", 12, 3, 99L, 98L);
    }

    private final VerificationRepository repository = mock(VerificationRepository.class);
    private final ReplaySpecs specs = mock(ReplaySpecs.class);
    private final SnapshotFolder snapshots = mock(SnapshotFolder.class);
    private final ReplayRunner runner = mock(ReplayRunner.class);
    private final ReplayThread replayThread = new ReplayThread();
    private final List<VerificationObserver.Finished> finished = new ArrayList<>();
    private final VerificationWorker worker = new VerificationWorker(repository, specs, snapshots, runner,
            replayThread, List.of(finished::add), Duration.ZERO);

    @AfterEach
    void stopReplayThread() {
        replayThread.destroy();
    }

    @Test
    void emptyQueueDoesNothing() {
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.empty());
        assertThat(worker.runOnce()).isFalse();
        verify(specs, never()).load(anyLong());
    }

    @Test
    void finishedReplayIsStoredForTheClaimedJob() throws Exception {
        VerificationResult result = mock(VerificationResult.class);
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(eq(indexSpec()), eq(Path.of("/srv/copies/shop.dump")), any())).thenReturn(result);

        assertThat(worker.runOnce()).isTrue();
        verify(repository).storeResult(41, result, null, indexSpec());
        verify(repository, never()).fail(anyLong(), anyString());
        verify(repository, never()).refuse(anyLong(), anyString());
    }

    @Test
    void refusedReplayEndsTheJobAsRefusedWithTheReason() throws Exception {
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any(), any())).thenThrow(new ReplayRefusedException("statement is not a SELECT"));

        assertThat(worker.runOnce()).isTrue();
        verify(repository).refuse(41, "statement is not a SELECT");
        verify(repository, never()).storeResult(anyLong(), any(), any(), any());
    }

    @Test
    void missingFolderOfCopiesRefusesTheJobWithoutStartingAReplay() throws Exception {
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.empty());

        worker.runOnce();
        verify(repository).refuse(eq(41L), org.mockito.ArgumentMatchers.contains("QOPT_SNAPSHOT_DIR"));
        verify(runner, never()).run(any(), any(), any());
    }

    @Test
    void uploadedCopyIsReadFromTheFolderOfUploads(@TempDir Path uploads) throws Exception {
        Path file = Files.createFile(uploads.resolve("0b2f.dump"));
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(specs.uploadedFile(41)).thenReturn(Optional.of("0b2f.dump"));
        when(snapshots.uploads()).thenReturn(Optional.of(uploads));

        worker.runOnce();
        verify(runner).run(eq(indexSpec()), eq(file), any());
    }

    @Test
    void missingUploadRefusesTheJobAndNamesTheFileThePersonKnows(@TempDir Path uploads) throws Exception {
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB), Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(specs.uploadedFile(41)).thenReturn(Optional.of("0b2f.dump"));
        when(snapshots.uploads()).thenReturn(Optional.of(uploads), Optional.empty());

        worker.runOnce();
        verify(repository).refuse(41, "database copy file not found: shop.dump");
        worker.runOnce();
        verify(repository).refuse(eq(41L), org.mockito.ArgumentMatchers.contains("QOPT_SNAPSHOT_UPLOAD_DIR"));
        verify(runner, never()).run(any(), any(), any());
    }

    @Test
    void errorDuringTheReplayEndsTheJobAsFailedAndTheWorkerGoesOn() throws Exception {
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB), Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any(), any()))
                .thenThrow(new NoClassDefFoundError("org/testcontainers/postgresql/PostgreSQLContainer"))
                .thenThrow(new StackOverflowError());

        assertThat(worker.runOnce()).isTrue();
        assertThat(worker.runOnce()).isTrue();
        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(repository, times(2)).fail(eq(41L), reason.capture());
        assertThat(reason.getAllValues()).containsExactly(
                "NoClassDefFoundError: org/testcontainers/postgresql/PostgreSQLContainer", "StackOverflowError");
        assertThat(finished).extracting(VerificationObserver.Finished::status)
                .containsExactly(VerificationStatus.FAILED, VerificationStatus.FAILED);
    }

    @Test
    void fatalErrorEndsTheJobAndIsThrownOn() throws Exception {
        when(repository.claim(41)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any(), any())).thenThrow(new OutOfMemoryError("Java heap space"));

        assertThatThrownBy(() -> worker.run(41)).isInstanceOf(OutOfMemoryError.class);
        verify(repository).fail(41, "OutOfMemoryError: Java heap space");
        assertThat(finished).isEmpty();
    }

    @Test
    void unexpectedErrorEndsTheJobAsFailedWithAShortReason() throws Exception {
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any(), any())).thenThrow(new SQLException("x".repeat(5000)));

        worker.runOnce();
        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(repository).fail(eq(41L), reason.capture());
        assertThat(reason.getValue()).startsWith("SQLException: ").hasSizeLessThanOrEqualTo(
                VerificationWorker.MAX_REASON_LENGTH);
    }

    @Test
    void errorWhileStoringTheResultMarksTheJobFailed() throws Exception {
        VerificationResult result = mock(VerificationResult.class);
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any(), any())).thenReturn(result);
        org.mockito.Mockito.doThrow(new IllegalStateException("verification 41 is not running"))
                .when(repository).storeResult(41, result, null, indexSpec());

        worker.runOnce();
        verify(repository).fail(41, "IllegalStateException: verification 41 is not running");
    }

    @Test
    void pollDrainsTheQueueAndStopsWhenItIsEmpty() throws Exception {
        VerificationRepository.Claimed second = new VerificationRepository.Claimed(42, 1, 8, 3, 10, 3, 1L, 2L);
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB), Optional.of(second), Optional.empty());
        when(specs.load(anyLong())).thenThrow(new ReplayRefusedException("no recorded execution"));

        worker.poll();
        verify(repository, times(3)).claimNext(Duration.ZERO);
        verify(repository).refuse(41, "no recorded execution");
        verify(repository).refuse(42, "no recorded execution");
    }

    @Test
    void sweepEndsAbandonedJobsAndReportsThem() {
        when(repository.failAbandoned(VerificationWorker.LEASE_GRACE, null, VerificationWorker.ABANDONED))
                .thenReturn(List.of(new VerificationRepository.Abandoned(40, 1, Duration.ofMinutes(3))));
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.empty());

        worker.poll();
        assertThat(finished).containsExactly(new VerificationObserver.Finished(40, 1, VerificationStatus.FAILED, null,
                Duration.ofMinutes(3)));
    }

    @Test
    void failedSearchForAbandonedJobsDoesNotStopTheQueue() {
        when(repository.failAbandoned(any(), any(), any())).thenThrow(new IllegalStateException("database gone"));
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.empty());

        worker.poll();
        verify(repository).claimNext(Duration.ZERO);
    }

    @Test
    void leaseIsHeldUntilTheResultIsStored() throws Exception {
        VerificationRepository.Lease lease = mock(VerificationRepository.Lease.class);
        when(repository.claim(41)).thenReturn(Optional.of(JOB));
        when(repository.lease(41)).thenReturn(lease);
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        VerificationResult result = mock(VerificationResult.class);
        when(runner.run(any(), any(), any())).thenReturn(result);

        worker.run(41);
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(repository, runner, lease);
        order.verify(repository).lease(41);
        order.verify(runner).run(any(), any(), any());
        order.verify(repository).storeResult(eq(41L), any(), any(), any());
        order.verify(lease).close();
    }

    @Test
    void failureToEndAJobDoesNotStopTheWorker() {
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB), Optional.empty());
        when(specs.load(41)).thenThrow(new ReplayRefusedException("no recorded execution"));
        org.mockito.Mockito.doThrow(new IllegalStateException("verification 41 is not queued or running"))
                .when(repository).refuse(41, "no recorded execution");

        worker.poll();
        verify(repository, times(2)).claimNext(Duration.ZERO);
    }

    @Test
    void reasonOfAnExceptionWithoutMessageNamesItsType() {
        assertThat(VerificationWorker.reason(new NullPointerException())).isEqualTo("NullPointerException");
        assertThatThrownBy(() -> VerificationWorker.reason(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void finishedReplayIsReportedWithItsVerdictAndRunsOnTheReplayThread() throws Exception {
        VerificationResult result = VerificationResults.improves();
        String[] thread = new String[1];
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any(), any())).thenAnswer(i -> {
            thread[0] = Thread.currentThread().getName();
            assertThat(Thread.currentThread().isVirtual()).isFalse();
            return result;
        });

        worker.runOnce();
        assertThat(thread[0]).isEqualTo(ReplayThread.NAME);
        assertThat(finished).singleElement().satisfies(f -> {
            assertThat(f.verificationId()).isEqualTo(41);
            assertThat(f.projectId()).isEqualTo(1);
            assertThat(f.status()).isEqualTo(VerificationStatus.DONE);
            assertThat(f.verdict()).isEqualTo(VerdictCode.IMPROVES);
            assertThat(f.duration().isNegative()).isFalse();
        });
    }

    @Test
    void refusedAndFailedJobsAreReportedWithoutVerdict() throws Exception {
        VerificationRepository.Claimed second = new VerificationRepository.Claimed(42, 2, 8, 3, 10, 3, 1L, 2L);
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB), Optional.of(second), Optional.empty());
        when(specs.load(41)).thenThrow(new ReplayRefusedException("no recorded execution"));
        when(specs.load(42)).thenThrow(new IllegalStateException("database gone"));

        worker.poll();
        assertThat(finished).extracting(VerificationObserver.Finished::status)
                .containsExactly(VerificationStatus.REFUSED, VerificationStatus.FAILED);
        assertThat(finished).extracting(VerificationObserver.Finished::verdict).containsOnlyNulls();
    }

    @Test
    void jobEndedElsewhereIsNotReported() {
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB), Optional.empty());
        when(specs.load(41)).thenThrow(new ReplayRefusedException("no recorded execution"));
        org.mockito.Mockito.doThrow(new IllegalStateException("verification 41 is not queued or running"))
                .when(repository).refuse(41, "no recorded execution");

        worker.poll();
        assertThat(finished).isEmpty();
    }

    @Test
    void failingObserverDoesNotStopTheWorker() {
        VerificationWorker withBadObserver = new VerificationWorker(repository, specs, snapshots, runner,
                replayThread, List.of(f -> {
                    throw new IllegalStateException("broker down");
                }, finished::add), Duration.ZERO);
        when(repository.claimNext(Duration.ZERO)).thenReturn(Optional.of(JOB), Optional.empty());
        when(specs.load(41)).thenThrow(new ReplayRefusedException("no recorded execution"));

        withBadObserver.poll();
        assertThat(finished).hasSize(1);
    }

    @Test
    void eventClaimsExactlyItsJob() throws Exception {
        VerificationResult result = VerificationResults.improves();
        when(repository.claim(41)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any(), any())).thenReturn(result);

        assertThat(worker.run(41)).contains(VerificationStatus.DONE);
        verify(repository).storeResult(41, result, null, indexSpec());
        verify(repository, never()).claimNext(any());
    }

    @Test
    void eventForAJobThatIsNotQueuedDoesNothing() {
        when(repository.claim(41)).thenReturn(Optional.empty());

        assertThat(worker.run(41)).isEmpty();
        verify(specs, never()).load(anyLong());
        assertThat(finished).isEmpty();
    }

    @Test
    void sweepOnlyTakesJobsOlderThanTheMinimumAge() {
        VerificationWorker sweep = new VerificationWorker(repository, specs, snapshots, runner, replayThread,
                List.of(), Duration.ofSeconds(60));
        when(repository.claimNext(Duration.ofSeconds(60))).thenReturn(Optional.empty());

        sweep.poll();
        verify(repository).claimNext(Duration.ofSeconds(60));
    }

    @Test
    void negativeMinimumAgeIsRejected() {
        assertThatThrownBy(() -> new VerificationWorker(repository, specs, snapshots, runner, replayThread,
                List.of(), Duration.ofSeconds(-1))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void interruptedReplayEndsTheJobAsFailed() throws Exception {
        when(repository.claim(41)).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any(), any())).thenThrow(new InterruptedException("stopped"));

        assertThat(worker.run(41)).contains(VerificationStatus.FAILED);
        assertThat(Thread.interrupted()).isTrue();
        verify(repository).fail(41, "InterruptedException: stopped");
    }
}
