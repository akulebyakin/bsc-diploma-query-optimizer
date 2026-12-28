package io.github.akulebyakin.qopt.worker.verification;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class StoredProgressTest {

    private final VerificationRepository repository = mock(VerificationRepository.class);
    private long now;
    private final StoredProgress progress = new StoredProgress(repository, 41, () -> now);

    @Test
    void stepsAreStoredAtOnceAndRunsAtMostOncePerInterval() {
        progress.preparing();
        for (int run = 1; run <= 20; run++) {
            progress.measuring(run);
            now += Duration.ofMillis(250).toNanos();
        }
        progress.judging();

        InOrder order = inOrder(repository);
        order.verify(repository).storeProgress(41, 2, null);
        for (int run : new int[] {1, 5, 9, 13, 17}) {
            order.verify(repository).storeProgress(41, 3, run);
        }
        order.verify(repository).storeProgress(41, 4, null);
        order.verifyNoMoreInteractions();
    }

    @Test
    void failedWriteDoesNotReachTheReplay() {
        doThrow(new IllegalStateException("database gone")).when(repository).storeProgress(41, 2, null);
        assertThatCode(progress::preparing).doesNotThrowAnyException();
    }
}
