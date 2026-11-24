package io.github.akulebyakin.qopt.platform.verification;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * File name checks of SCR-12 for folder settings that are written relative to the working directory. Found by
 * SpotBugs (NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE): with {@code QOPT_SNAPSHOT_DIR=.} the resolved file had no parent
 * and registering any name ended in a NullPointerException (HTTP 500) instead of V-16.
 */
class SnapshotServiceFolderTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final SnapshotRepository repository = mock(SnapshotRepository.class);

    @ParameterizedTest
    @ValueSource(strings = {".", "./", "dumps/.."})
    void missingFileInTheWorkingDirectoryIsV16(String folder) {
        SnapshotService service = new SnapshotService(jdbc, repository, folder);
        assertThatThrownBy(() -> service.add(1, "no-such-copy.dump", null))
                .isInstanceOfSatisfying(SnapshotService.Rejected.class,
                        r -> org.assertj.core.api.Assertions.assertThat(r.messageId()).isEqualTo("V-16"));
        verifyNoInteractions(repository);
    }

    @Test
    void pathOutsideARelativeFolderIsV16() {
        SnapshotService service = new SnapshotService(jdbc, repository, "dumps");
        assertThatThrownBy(() -> service.add(1, "../pom.xml", null))
                .isInstanceOfSatisfying(SnapshotService.Rejected.class,
                        r -> org.assertj.core.api.Assertions.assertThat(r.messageId()).isEqualTo("V-16"));
    }
}
