package io.github.akulebyakin.qopt.replay.snapshot;

import java.util.List;
import java.util.Map;

/**
 * What the snapshot container was, for the verification evidence.
 *
 * @param imageReference    configured image reference (with digest)
 * @param imageId           local image id of the started container
 * @param repoDigests       repository digests of that image
 * @param containerId       Docker id of the per-job container
 * @param cpusRequested     configured CPU limit
 * @param memoryRequested   configured memory limit in bytes
 * @param nanoCpusApplied   CPU limit reported by Docker for the container (1e9 = one CPU)
 * @param memoryApplied     memory limit reported by Docker, bytes
 * @param shmBytes          configured {@code /dev/shm} size
 * @param snapshotSha256    SHA-256 of the {@code pg_dump -Fc} file
 * @param snapshotBytes     size of that file
 * @param serverVersion     {@code server_version}
 * @param settings          relevant PostgreSQL settings as reported by {@code pg_settings}, plus database collation
 */
public record SnapshotEvidence(String imageReference, String imageId, List<String> repoDigests, String containerId,
                               double cpusRequested, long memoryRequested, Long nanoCpusApplied, Long memoryApplied,
                               long shmBytes, String snapshotSha256, long snapshotBytes, String serverVersion,
                               Map<String, String> settings) {

    public SnapshotEvidence {
        repoDigests = List.copyOf(repoDigests);
        settings = Map.copyOf(settings);
    }
}
