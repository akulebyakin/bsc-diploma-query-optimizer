package io.github.akulebyakin.qopt.platform.verification;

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

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.VerificationResult;

import org.junit.jupiter.api.Test;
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
    private final SnapshotService snapshots = mock(SnapshotService.class);
    private final ReplayRunner runner = mock(ReplayRunner.class);
    private final VerificationWorker worker = new VerificationWorker(repository, specs, snapshots, runner);

    @Test
    void emptyQueueDoesNothing() {
        when(repository.claimNext()).thenReturn(Optional.empty());
        assertThat(worker.runOnce()).isFalse();
        verify(specs, never()).load(anyLong());
    }

    @Test
    void finishedReplayIsStoredForTheClaimedJob() throws Exception {
        VerificationResult result = mock(VerificationResult.class);
        when(repository.claimNext()).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(indexSpec(), Path.of("/srv/copies/shop.dump"))).thenReturn(result);

        assertThat(worker.runOnce()).isTrue();
        verify(repository).storeResult(41, result, null);
        verify(repository, never()).fail(anyLong(), anyString());
        verify(repository, never()).refuse(anyLong(), anyString());
    }

    @Test
    void refusedReplayEndsTheJobAsRefusedWithTheReason() throws Exception {
        when(repository.claimNext()).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any())).thenThrow(new ReplayRefusedException("statement is not a SELECT"));

        assertThat(worker.runOnce()).isTrue();
        verify(repository).refuse(41, "statement is not a SELECT");
        verify(repository, never()).storeResult(anyLong(), any(), any());
    }

    @Test
    void missingFolderOfCopiesRefusesTheJobWithoutStartingAReplay() throws Exception {
        when(repository.claimNext()).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.empty());

        worker.runOnce();
        verify(repository).refuse(eq(41L), org.mockito.ArgumentMatchers.contains("QOPT_SNAPSHOT_DIR"));
        verify(runner, never()).run(any(), any());
    }

    @Test
    void unexpectedErrorEndsTheJobAsFailedWithAShortReason() throws Exception {
        when(repository.claimNext()).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any())).thenThrow(new SQLException("x".repeat(5000)));

        worker.runOnce();
        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(repository).fail(eq(41L), reason.capture());
        assertThat(reason.getValue()).startsWith("SQLException: ").hasSizeLessThanOrEqualTo(
                VerificationWorker.MAX_REASON_LENGTH);
    }

    @Test
    void errorWhileStoringTheResultMarksTheJobFailed() throws Exception {
        VerificationResult result = mock(VerificationResult.class);
        when(repository.claimNext()).thenReturn(Optional.of(JOB));
        when(specs.load(41)).thenReturn(indexSpec());
        when(snapshots.folder()).thenReturn(Optional.of(Path.of("/srv/copies")));
        when(runner.run(any(), any())).thenReturn(result);
        org.mockito.Mockito.doThrow(new IllegalStateException("verification 41 is not running"))
                .when(repository).storeResult(41, result, null);

        worker.runOnce();
        verify(repository).fail(41, "IllegalStateException: verification 41 is not running");
    }

    @Test
    void pollDrainsTheQueueAndStopsWhenItIsEmpty() throws Exception {
        VerificationRepository.Claimed second = new VerificationRepository.Claimed(42, 1, 8, 3, 10, 3, 1L, 2L);
        when(repository.claimNext()).thenReturn(Optional.of(JOB), Optional.of(second), Optional.empty());
        when(specs.load(anyLong())).thenThrow(new ReplayRefusedException("no recorded execution"));

        worker.poll();
        verify(repository, times(3)).claimNext();
        verify(repository).refuse(41, "no recorded execution");
        verify(repository).refuse(42, "no recorded execution");
    }

    @Test
    void failureToEndAJobDoesNotStopTheWorker() {
        when(repository.claimNext()).thenReturn(Optional.of(JOB), Optional.empty());
        when(specs.load(41)).thenThrow(new ReplayRefusedException("no recorded execution"));
        org.mockito.Mockito.doThrow(new IllegalStateException("verification 41 is not queued or running"))
                .when(repository).refuse(41, "no recorded execution");

        worker.poll();
        verify(repository, times(2)).claimNext();
    }

    @Test
    void reasonOfAnExceptionWithoutMessageNamesItsType() {
        assertThat(VerificationWorker.reason(new NullPointerException())).isEqualTo("NullPointerException");
        assertThatThrownBy(() -> VerificationWorker.reason(null)).isInstanceOf(NullPointerException.class);
    }
}
