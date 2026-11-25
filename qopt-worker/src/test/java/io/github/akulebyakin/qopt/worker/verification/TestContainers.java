package io.github.akulebyakin.qopt.worker.verification;

import java.time.Duration;

import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;
import io.github.akulebyakin.qopt.worker.copy.CopyContainerProperties;

import org.springframework.util.unit.DataSize;

/** Container settings for unit tests: the defaults of ADR 0005. */
final class TestContainers {

    private TestContainers() {
    }

    static CopyContainerProperties defaults() {
        return new CopyContainerProperties(ContainerSettings.DEFAULT_IMAGE, 2.0, DataSize.ofGigabytes(2),
                DataSize.ofMegabytes(256), "512MB", Duration.ofMinutes(30));
    }
}
