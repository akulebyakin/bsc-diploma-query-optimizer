package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** The min-interval rule and the observers of the analysis trigger, with the service and repository mocked. */
class AnalysisTriggerTest {

    private static final Duration INTERVAL = Duration.ofMinutes(5);
    private static final AnalysisRun RUN = new AnalysisRun(9L, 3, Instant.EPOCH, Instant.EPOCH, 2, 1, 10, 10_000,
            AnalysisRun.SKIPPED, "none", 0, 0, 0, 0, 0);

    private final AnalysisService service = mock(AnalysisService.class);
    private final AnalysisRepository repository = mock(AnalysisRepository.class);
    private final List<AnalysisObserver.Finished> finished = new ArrayList<>();
    private final AnalysisTrigger trigger = new AnalysisTrigger(service, repository, List.of(f -> {
        throw new IllegalStateException("broker down");
    }, finished::add), INTERVAL);

    @Test
    void requestedAnalysisAlwaysRunsAndIsReported() {
        when(service.analyze(3)).thenReturn(Optional.of(RUN));
        assertThat(trigger.runRequested(3)).contains(RUN);
        verify(repository, never()).automaticAnalysisDue(anyLong(), org.mockito.ArgumentMatchers.any());
        assertThat(finished).singleElement().satisfies(f -> {
            assertThat(f.analysisRunId()).isEqualTo(9);
            assertThat(f.trigger()).isEqualTo(AnalysisObserver.Trigger.REQUESTED);
        });
    }

    @Test
    void automaticAnalysisRunsOnlyWhenDue() {
        when(repository.automaticAnalysisDue(3, INTERVAL)).thenReturn(false, true);
        when(service.analyze(3)).thenReturn(Optional.of(RUN));

        assertThat(trigger.runAutomatic(3)).isEmpty();
        verify(service, never()).analyze(3);
        assertThat(trigger.runAutomatic(3)).contains(RUN);
        assertThat(finished).singleElement().extracting(AnalysisObserver.Finished::trigger)
                .isEqualTo(AnalysisObserver.Trigger.AUTOMATIC);
    }

    @Test
    void unknownProjectIsNotReported() {
        when(service.analyze(4)).thenReturn(Optional.empty());
        assertThat(trigger.runRequested(4)).isEmpty();
        assertThat(finished).isEmpty();
    }

    @Test
    void negativeIntervalIsRejected() {
        assertThatThrownBy(() -> new AnalysisTrigger(service, repository, List.of(), Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
