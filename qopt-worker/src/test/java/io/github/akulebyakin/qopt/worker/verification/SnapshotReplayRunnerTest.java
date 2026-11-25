package io.github.akulebyakin.qopt.worker.verification;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;

import io.github.akulebyakin.qopt.replay.ReplayRefusedException;

import org.junit.jupiter.api.Test;

/** Preconditions the replay runner checks before it starts a container (no Docker needed). */
class SnapshotReplayRunnerTest {

    private final SnapshotReplayRunner runner = new SnapshotReplayRunner(TestContainers.defaults());

    @Test
    void suggestionsOtherThanAnIndexAreRefused() {
        ReplaySpec spec = new ReplaySpec(1, "N_PLUS_ONE_FIX", null, "select 1", List.of(), "a.dump", 10, 3, 1L, 2L);
        assertThatThrownBy(() -> runner.run(spec, Path.of("/nowhere/a.dump")))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("N_PLUS_ONE_FIX");
    }

    @Test
    void indexSuggestionWithoutItsStatementIsRefused() {
        ReplaySpec spec = new ReplaySpec(1, "CREATE_INDEX", "CREATE INDEX i ON t (c)", null, null, "a.dump", 10, 3,
                1L, 2L);
        assertThatThrownBy(() -> runner.run(spec, Path.of("/nowhere/a.dump")))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("recorded");
    }

    @Test
    void indexSuggestionWithoutDdlIsRefused() {
        ReplaySpec spec = new ReplaySpec(1, "CREATE_INDEX", null, "select c from t where c = ?", List.of(), "a.dump",
                10, 3, 1L, 2L);
        assertThatThrownBy(() -> runner.run(spec, Path.of("/nowhere/a.dump")))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("CREATE INDEX");
    }

    @Test
    void missingCopyFileIsRefusedBeforeAContainerStarts() {
        ReplaySpec spec = new ReplaySpec(1, "CREATE_INDEX", "CREATE INDEX i ON t (c)", "select c from t where c = ?",
                List.of(), "a.dump", 10, 3, 1L, 2L);
        assertThatThrownBy(() -> runner.run(spec, Path.of("/nowhere/a.dump")))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("a.dump");
    }
}
