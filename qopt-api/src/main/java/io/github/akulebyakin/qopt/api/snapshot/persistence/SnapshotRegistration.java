package io.github.akulebyakin.qopt.api.snapshot.persistence;

/** Insert of {@link SnapshotRepository} that refers to the project and the account by id without loading them. */
public interface SnapshotRegistration {

    /**
     * Inserts a registration and returns its id.
     *
     * @param registeredByUserId account of the DBA, or {@code null}
     * @throws org.springframework.dao.DataIntegrityViolationException when the project already has a file with this
     *                                                                  SHA-256 ({@code database_snapshot_file_uq})
     */
    long register(long projectId, String fileName, String fileSha256, long sizeBytes, String serverVersion,
            Long registeredByUserId);
}
