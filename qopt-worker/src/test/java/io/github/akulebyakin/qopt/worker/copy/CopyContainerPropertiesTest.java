package io.github.akulebyakin.qopt.worker.copy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Duration;

import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;

import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

/** Container settings of restored copies and the snapshot folder, checked at start-up. */
class CopyContainerPropertiesTest {

    @Test
    void configuredMemoryReachesTheContainerSettings() {
        ContainerSettings s = new CopyContainerProperties(ContainerSettings.DEFAULT_IMAGE, 2.0, DataSize.ofGigabytes(1),
                DataSize.ofMegabytes(256), "512MB", Duration.ofMinutes(30)).toSettings();
        assertThat(s.memoryBytes()).isEqualTo(1024L * 1024 * 1024);
        assertThat(s.cpus()).isEqualTo(2.0);
        assertThat(s.image()).isEqualTo(ContainerSettings.DEFAULT_IMAGE);
    }

    @Test
    void wrongValuesStopStartUp() {
        assertThatThrownBy(() -> new CopyContainerProperties("postgres:18.0", 2.0, DataSize.ofGigabytes(1),
                DataSize.ofMegabytes(256), "512MB", Duration.ofMinutes(30)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("digest");
        assertThatThrownBy(() -> new CopyContainerProperties(ContainerSettings.DEFAULT_IMAGE, 2.0, null,
                DataSize.ofMegabytes(256), "512MB", Duration.ofMinutes(30)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void snapshotFolderIsOptional() {
        assertThat(new SnapshotFolder("  ").folder()).isEmpty();
        assertThat(new SnapshotFolder(null).folder()).isEmpty();
        assertThat(new SnapshotFolder(" /srv/copies ").folder()).contains(Path.of("/srv/copies"));
    }

    @Test
    void folderOfUploadsIsOptionalToo() {
        assertThat(new SnapshotFolder("/srv/copies").uploads()).isEmpty();
        assertThat(new SnapshotFolder(null, null).uploads()).isEmpty();
        assertThat(new SnapshotFolder("", " /srv/uploads ").uploads()).contains(Path.of("/srv/uploads"));
    }
}
