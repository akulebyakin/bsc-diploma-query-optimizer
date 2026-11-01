package io.github.akulebyakin.qopt.replay.snapshot;

import java.util.Objects;

/**
 * Fixed resources and settings of the per-job snapshot container (ADR 0005). Recorded with every result.
 *
 * @param image         image reference, pinned by digest
 * @param cpus          CPU limit ({@code --cpus})
 * @param memoryBytes   memory limit ({@code --memory})
 * @param shmBytes      size of {@code /dev/shm} (PostgreSQL shared memory for parallel workers)
 * @param sharedBuffers explicit {@code shared_buffers}
 */
public record ContainerSettings(String image, double cpus, long memoryBytes, long shmBytes, String sharedBuffers) {

    /** {@code postgres:18.0} as used by the pinned PetClinic, by digest (bench/petclinic/README.md). */
    public static final String DEFAULT_IMAGE =
            "postgres:18.0@sha256:41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c";

    private static final long MIB = 1024L * 1024L;

    public ContainerSettings {
        Objects.requireNonNull(image, "image");
        Objects.requireNonNull(sharedBuffers, "sharedBuffers");
        if (!(cpus > 0) || memoryBytes <= 0 || shmBytes <= 0) {
            throw new IllegalArgumentException("container limits must be positive");
        }
        if (!sharedBuffers.matches("[0-9]+(kB|MB|GB)")) {
            throw new IllegalArgumentException("sharedBuffers must look like 512MB");
        }
    }

    /** ADR 0005 defaults: 2 CPUs, 2 GiB, 256 MiB shared memory, {@code shared_buffers=512MB}. */
    public static ContainerSettings defaults() {
        return new ContainerSettings(DEFAULT_IMAGE, 2.0, 2048 * MIB, 256 * MIB, "512MB");
    }

    public ContainerSettings withImage(String value) {
        return new ContainerSettings(value, cpus, memoryBytes, shmBytes, sharedBuffers);
    }
}
