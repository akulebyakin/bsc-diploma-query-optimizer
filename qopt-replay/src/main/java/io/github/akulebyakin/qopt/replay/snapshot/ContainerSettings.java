package io.github.akulebyakin.qopt.replay.snapshot;

import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fixed resources and settings of the per-job snapshot container (ADR 0005). Recorded with every result.
 *
 * @param image          image reference pinned by digest ({@code name:tag@sha256:<64 hex>}); null = one of
 *                       {@link #IMAGES} by the PostgreSQL version of the database copy (ADR 0074)
 * @param cpus           CPU limit ({@code --cpus})
 * @param memoryBytes    memory limit ({@code --memory})
 * @param shmBytes       size of {@code /dev/shm} (PostgreSQL shared memory for parallel workers)
 * @param sharedBuffers  explicit {@code shared_buffers}
 * @param restoreTimeout upper bound for {@code pg_restore}
 */
public record ContainerSettings(String image, double cpus, long memoryBytes, long shmBytes, String sharedBuffers,
                                Duration restoreTimeout) {

    /** {@code postgres:18.0} as used by the pinned PetClinic, by digest (bench/petclinic/README.md). */
    public static final String DEFAULT_IMAGE =
            "postgres:18.0@sha256:41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c";

    /** Pinned image per major version: a copy is replayed on the version it comes from, because plans differ. */
    public static final SortedMap<Integer, String> IMAGES = Collections.unmodifiableSortedMap(new TreeMap<>(Map.of(
            16, "postgres:16.16@sha256:8c56a5f8982cf54400049fdfa1887ac6c3894f9a3c2e1c96646a69a7b9751084",
            17, "postgres:17.12@sha256:00bac32e99d4924150fa2a55aa5ae7ef0cea493b04f9484af55219ca20152a57",
            18, DEFAULT_IMAGE)));
    /** {@code pg_restore} reads archive version 1.16 (written by pg_dump 17 and later) only from this version on. */
    private static final int READS_ARCHIVE_16 = 17;

    private static final Pattern PINNED = Pattern.compile(".+@(sha256:[0-9a-f]{64})");
    private static final long MIB = 1024L * 1024L;

    public ContainerSettings {
        Objects.requireNonNull(sharedBuffers, "sharedBuffers");
        Objects.requireNonNull(restoreTimeout, "restoreTimeout");
        if (image != null && !PINNED.matcher(image).matches()) {
            throw new IllegalArgumentException("image must be pinned by digest (name@sha256:<64 hex>): " + image);
        }
        if (!(cpus > 0) || memoryBytes <= 0 || shmBytes <= 0 || restoreTimeout.isNegative() || restoreTimeout.isZero()) {
            throw new IllegalArgumentException("container limits and timeout must be positive");
        }
        if (!sharedBuffers.matches("[0-9]+(kB|MB|GB)")) {
            throw new IllegalArgumentException("sharedBuffers must look like 512MB");
        }
    }

    /** ADR 0005 defaults: 2 CPUs, 2 GiB, 256 MiB shared memory, {@code shared_buffers=512MB}; restore within 30 min. */
    public static ContainerSettings defaults() {
        return new ContainerSettings(null, 2.0, 2048 * MIB, 256 * MIB, "512MB", Duration.ofMinutes(30));
    }

    /**
     * These settings with an image: the configured one, else the image of the copy's major version, or of the next one
     * when that version is not pinned or cannot read the archive.
     */
    ContainerSettings forCopy(DumpHeader.Info copy) {
        if (image != null) {
            return this;
        }
        if (copy == null) {
            return withImage(DEFAULT_IMAGE);
        }
        int major = copy.archiveMinor() >= 16 ? Math.max(copy.serverMajor(), READS_ARCHIVE_16) : copy.serverMajor();
        SortedMap<Integer, String> candidates = IMAGES.tailMap(major);
        return withImage(candidates.isEmpty() ? DEFAULT_IMAGE : candidates.get(candidates.firstKey()));
    }

    ContainerSettings withImage(String value) {
        return new ContainerSettings(value, cpus, memoryBytes, shmBytes, sharedBuffers, restoreTimeout);
    }

    /** The pinned digest, e.g. {@code sha256:41fc...}; only for settings with an image. */
    public String digest() {
        Matcher m = PINNED.matcher(image);
        m.matches();
        return m.group(1);
    }
}
