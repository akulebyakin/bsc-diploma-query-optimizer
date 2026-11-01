package io.github.akulebyakin.qopt.replay.snapshot;

import java.util.List;
import java.util.Map;

/**
 * What the snapshot container was, for the verification evidence.
 *
 * @param imageReference    configured image reference (with digest)
 * @param imageId           local image id of the started container
 * @param repoDigests       repository digests of that image; contain the pinned digest (checked at start)
 * @param containerId       Docker id of the per-job container
 * @param cpusRequested     configured CPU limit
 * @param memoryRequested   configured memory limit in bytes
 * @param nanoCpusApplied   CPU limit in the container's Docker host configuration (1e9 = one CPU)
 * @param memoryApplied     memory limit in the container's Docker host configuration, bytes
 * @param cgroupCpuMax      content of {@code /sys/fs/cgroup/cpu.max} inside the container (quota and period), or null
 * @param cgroupMemoryMax   content of {@code /sys/fs/cgroup/memory.max} inside the container, or null
 * @param shmBytes          configured {@code /dev/shm} size
 * @param snapshotSha256    SHA-256 of the {@code pg_dump -Fc} file, computed on the host and again inside the container
 * @param snapshotBytes     size of that file
 * @param dumpedFrom        server version the dump was taken from ({@code pg_restore -l} header)
 * @param dumpedBy          {@code pg_dump} version that wrote the dump
 * @param serverVersion     {@code version()}
 * @param settings          relevant PostgreSQL settings as reported by {@code pg_settings}, plus template collation
 * @param jdbcDriverVersion PostgreSQL JDBC driver version used for the replay
 * @param prepareThreshold  {@code prepareThreshold} set in every replay connection URL
 * @param javaVersion       JVM running the replay ({@code java.vm.vendor}, {@code java.runtime.version})
 * @param notes             caveats about the container, e.g. limits that could not be read back
 */
public record SnapshotEvidence(String imageReference, String imageId, List<String> repoDigests, String containerId,
                               double cpusRequested, long memoryRequested, Long nanoCpusApplied, Long memoryApplied,
                               String cgroupCpuMax, String cgroupMemoryMax, long shmBytes, String snapshotSha256,
                               long snapshotBytes, String dumpedFrom, String dumpedBy, String serverVersion,
                               Map<String, String> settings, String jdbcDriverVersion, int prepareThreshold,
                               String javaVersion, List<String> notes) {

    public SnapshotEvidence {
        repoDigests = List.copyOf(repoDigests);
        settings = Map.copyOf(settings);
        notes = List.copyOf(notes);
    }
}
