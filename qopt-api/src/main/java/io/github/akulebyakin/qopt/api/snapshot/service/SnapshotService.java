package io.github.akulebyakin.qopt.api.snapshot.service;

import java.io.InputStream;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRepository;
import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRow;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Database copies (SCR-12): a DBA or an administrator uploads a {@code pg_dump -Fc} file in parts (ADR 0078) or names a
 * file of the server folder (ADR 0010); the service checks it and registers its name, size, server version and
 * SHA-256. The file is read outside the database transaction, so that hashing a large dump does not hold a connection.
 */
@Service
@EnableConfigurationProperties(SnapshotProperties.class)
public class SnapshotService {

    private static final Logger log = LoggerFactory.getLogger(SnapshotService.class);

    /** A pg_dump header is much shorter than this. */
    private static final long HEADER_BYTES = 4096;
    private static final Set<VerificationStatus> ACTIVE =
            Set.of(VerificationStatus.QUEUED, VerificationStatus.RUNNING);

    private final SnapshotRepository snapshots;
    private final ProjectService projects;
    private final CurrentUser currentUser;
    private final SnapshotProperties properties;
    private final UploadStore uploads;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public SnapshotService(SnapshotRepository snapshots, ProjectService projects, CurrentUser currentUser,
            SnapshotProperties properties, UploadStore uploads, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.snapshots = snapshots;
        this.projects = projects;
        this.currentUser = currentUser;
        this.properties = properties;
        this.uploads = uploads;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Database copies of a project, newest first (operation {@code listSnapshots}).
     *
     * @param mayAdd tell how to add one: the server folder with its dump files and the limits of an upload
     * @throws ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public SnapshotCatalog list(long projectId, boolean mayAdd) {
        projects.requireExists(projectId);
        List<SnapshotRow> rows = snapshots.findRows(projectId);
        SnapshotCatalog.Folder folder = null;
        SnapshotCatalog.UploadLimits upload = null;
        if (mayAdd && properties.folder().isPresent()) {
            Set<String> added = rows.stream().filter(row -> row.storedName() == null).map(SnapshotRow::fileName)
                    .collect(Collectors.toSet());
            folder = new SnapshotCatalog.Folder(properties.hostDir(), DumpFile.files(properties.folder()).stream()
                    .filter(file -> !added.contains(file.fileName())).toList());
        }
        if (mayAdd && properties.uploadFolder().isPresent()) {
            upload = new SnapshotCatalog.UploadLimits(properties.maxUploadSize().toBytes(),
                    properties.partSize().toBytes());
        }
        return new SnapshotCatalog(rows.stream().map(SnapshotService::toView).toList(),
                properties.folder().isPresent(), folder, upload);
    }

    /**
     * Registers a file of the server folder (operation {@code addSnapshot}).
     *
     * @throws ApiException {@code NOT_FOUND} (unknown project), {@code SNAPSHOT_NOT_IN_FOLDER}, {@code SNAPSHOT_FORMAT},
     *                      {@code SNAPSHOT_VERSION} (see {@link DumpFile#inspect}) or {@code SNAPSHOT_EXISTS} (ERR-14:
     *                      the project has a file with the same SHA-256)
     */
    public SnapshotView add(long projectId, String fileName) {
        projects.requireExists(projectId);
        return register(projectId, DumpFile.inspect(properties.folder(), fileName), null, () -> { });
    }

    /**
     * Starts an upload, or finds the caller's unfinished upload of the same file (operation
     * {@code createSnapshotUpload}).
     *
     * @param lastModified time of the file in the browser, in milliseconds; tells two files with one name apart
     * @throws ApiException {@code NOT_FOUND} (unknown project or uploads are off), {@code SNAPSHOT_TOO_LARGE},
     *                      {@code SNAPSHOT_NO_SPACE}
     */
    public SnapshotUpload startUpload(long projectId, String fileName, long sizeBytes, long lastModified) {
        projects.requireExists(projectId);
        return uploads.start(new UploadStore.Meta(projectId, userId(), DumpFile.displayName(fileName), sizeBytes,
                lastModified));
    }

    /**
     * Stores the next part (operation {@code uploadSnapshotPart}). The first part already tells whether the file is a
     * dump of a supported version, so a wrong file is refused before the rest is sent.
     *
     * @throws ApiException see {@link UploadStore#append}; {@code SNAPSHOT_FORMAT}, {@code SNAPSHOT_VERSION}
     */
    public SnapshotUpload uploadPart(long projectId, UUID uploadId, long offset, InputStream body) {
        SnapshotUpload upload = uploads.append(projectId, userId(), uploadId, offset, body);
        if (offset == 0 && (upload.offset() >= HEADER_BYTES || upload.offset() == upload.sizeBytes())) {
            endOnRefusal(uploadId, () -> DumpFile.header(uploads.partFile(uploadId)));
        }
        return upload;
    }

    /**
     * Checks a complete upload and registers it (operation {@code completeSnapshotUpload}). A refused file is removed.
     *
     * @throws ApiException {@code NOT_FOUND}, {@code SNAPSHOT_UPLOAD_OFFSET} (bytes are missing),
     *                      {@code SNAPSHOT_FORMAT}, {@code SNAPSHOT_VERSION}, {@code SNAPSHOT_EXISTS}
     */
    public SnapshotView completeUpload(long projectId, UUID uploadId) {
        UploadStore.Finished finished = uploads.finished(projectId, userId(), uploadId);
        return endOnRefusal(uploadId, () -> register(projectId, DumpFile.read(finished.file(), finished.fileName()),
                finished.storedName(), () -> uploads.keep(uploadId)));
    }

    /** Removes an unfinished upload (operation {@code cancelSnapshotUpload}). */
    public void cancelUpload(long projectId, UUID uploadId) {
        uploads.requireOwn(projectId, userId(), uploadId);
        uploads.cancel(uploadId);
    }

    /**
     * Deletes a copy (operation {@code deleteSnapshot}): it leaves the lists, and the file of an upload is erased. The
     * row stays, so the results of its verifications stay; a file of the server folder belongs to the operator and
     * stays too.
     *
     * @throws ApiException {@code NOT_FOUND}, or {@code SNAPSHOT_IN_USE} while a verification is queued or running
     */
    public void delete(long projectId, long snapshotId) {
        SnapshotRow row = snapshots.findRows(projectId).stream().filter(r -> r.id() == snapshotId).findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "no database copy " + snapshotId));
        Integer changed = transaction.execute(status -> snapshots.markDeleted(snapshotId, clock.instant(), ACTIVE));
        if (changed == null || changed == 0) {
            throw new ApiException(ErrorCode.SNAPSHOT_IN_USE, "a verification uses the database copy");
        }
        if (row.storedName() != null) {
            uploads.deleteStored(row.storedName());
        }
        log.info("Database copy {} of project {} deleted", snapshotId, projectId);
    }

    private SnapshotView register(long projectId, DumpFile file, String storedName, Runnable beforeCommit) {
        Long userId = currentUser.id().orElse(null);
        SnapshotRow row = transaction.execute(status -> {
            if (snapshots.existsFile(projectId, file.sha256())) {
                throw exists();
            }
            long id;
            try {
                id = snapshots.register(projectId, file.fileName(), file.sha256(), file.sizeBytes(),
                        file.serverVersion(), storedName, userId);
            } catch (DataIntegrityViolationException e) {
                // registered at the same moment by someone else (unique project and SHA-256)
                throw exists();
            }
            beforeCommit.run();
            return snapshots.findRow(id).orElseThrow();
        });
        log.info("Database copy {} registered for project {}", row.id(), projectId);
        return toView(row);
    }

    /** Runs a check of an upload and removes the upload when the file is refused, since sending it again cannot help. */
    private <T> T endOnRefusal(UUID uploadId, Supplier<T> check) {
        try {
            return check.get();
        } catch (ApiException e) {
            uploads.cancel(uploadId);
            throw e;
        }
    }

    private long userId() {
        return currentUser.id().orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN, "uploads need an account"));
    }

    private static SnapshotView toView(SnapshotRow row) {
        return new SnapshotView(row.id(), row.fileName(), row.serverVersion(), row.sizeBytes(), row.registeredAt(),
                row.registeredBy(), row.storedName() != null);
    }

    private static ApiException exists() {
        return new ApiException(ErrorCode.SNAPSHOT_EXISTS, "the same file is already registered for the project");
    }
}
