package io.github.akulebyakin.qopt.worker.copy;

import java.time.Duration;

import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Resources of the PostgreSQL container that a database copy is restored into, for an analysis or a verification
 * ({@code qopt.replay.container.*}, ADR 0005). The defaults are those of ADR 0005; the worker's {@code qopt-worker.yml}
 * lowers the memory for the production VM (architecture section 12). The values used are recorded with every
 * verification result ({@code verification_run.cpu_limit}, {@code memory_limit_mb}, evidence).
 *
 * @param image          image pinned by digest; unset = by the PostgreSQL version of the copy (ADR 0074)
 * @param cpus           CPU limit
 * @param memory         memory limit (also the swap limit)
 * @param shm            size of {@code /dev/shm}
 * @param sharedBuffers  explicit {@code shared_buffers}, e.g. {@code 512MB}
 * @param restoreTimeout upper bound for {@code pg_restore}
 */
@ConfigurationProperties("qopt.replay.container")
public record CopyContainerProperties(
        String image,
        @DefaultValue("2.0") double cpus,
        @DefaultValue("2GB") DataSize memory,
        @DefaultValue("256MB") DataSize shm,
        @DefaultValue("512MB") String sharedBuffers,
        @DefaultValue("30m") Duration restoreTimeout) {

    public CopyContainerProperties {
        // checked here so that a wrong value stops start-up instead of failing the first job
        toSettings(image, cpus, memory, shm, sharedBuffers, restoreTimeout);
    }

    /** The settings for {@code SnapshotDatabase.start}. */
    public ContainerSettings toSettings() {
        return toSettings(image, cpus, memory, shm, sharedBuffers, restoreTimeout);
    }

    private static ContainerSettings toSettings(String image, double cpus, DataSize memory, DataSize shm,
                                                String sharedBuffers, Duration restoreTimeout) {
        if (memory == null || shm == null) {
            throw new IllegalArgumentException("qopt.replay.container.memory and shm must be set");
        }
        return new ContainerSettings(image == null || image.isBlank() ? null : image, cpus, memory.toBytes(), shm.toBytes(), sharedBuffers, restoreTimeout);
    }
}
