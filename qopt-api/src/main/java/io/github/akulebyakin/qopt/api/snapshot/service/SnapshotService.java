package io.github.akulebyakin.qopt.api.snapshot.service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRepository;
import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRow;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Database copies (SCR-12, ADR 0010), ported from {@code qopt-platform}'s {@code SnapshotService}: a DBA names a
 * {@code pg_dump -Fc} file in the server folder; the service checks it and registers its name, size, server version and
 * SHA-256. Nothing is uploaded. The file is read outside the database transaction, so that hashing a large dump does
 * not hold a connection.
 */
@Service
@EnableConfigurationProperties(SnapshotProperties.class)
public class SnapshotService {

    private static final Logger log = LoggerFactory.getLogger(SnapshotService.class);

    private final SnapshotRepository snapshots;
    private final ProjectService projects;
    private final CurrentUser currentUser;
    private final SnapshotProperties properties;
    private final TransactionTemplate transaction;

    public SnapshotService(SnapshotRepository snapshots, ProjectService projects, CurrentUser currentUser,
            SnapshotProperties properties, PlatformTransactionManager transactionManager) {
        this.snapshots = snapshots;
        this.projects = projects;
        this.currentUser = currentUser;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Database copies of a project, newest first (operation {@code listSnapshots}).
     *
     * @param withFiles list the dump files of the folder too, for a user who may add one
     * @throws ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public SnapshotCatalog list(long projectId, boolean withFiles) {
        projects.requireExists(projectId);
        List<SnapshotView> items = snapshots.findRows(projectId).stream().map(SnapshotService::toView).toList();
        Set<String> registered = items.stream().map(SnapshotView::fileName).collect(Collectors.toSet());
        List<String> files = withFiles ? DumpFile.names(properties.folder()).stream()
                .filter(name -> !registered.contains(name)).toList() : List.of();
        return new SnapshotCatalog(items, properties.folder().isPresent(), files);
    }

    /**
     * Registers a file of the folder (operation {@code addSnapshot}).
     *
     * @throws ApiException {@code NOT_FOUND} (unknown project), {@code SNAPSHOT_NOT_IN_FOLDER}, {@code SNAPSHOT_FORMAT},
     *                      {@code SNAPSHOT_VERSION} (see {@link DumpFile#inspect}) or {@code SNAPSHOT_EXISTS} (ERR-14:
     *                      the project has a file with the same SHA-256)
     */
    public SnapshotView add(long projectId, String fileName) {
        projects.requireExists(projectId);
        DumpFile file = DumpFile.inspect(properties.folder(), fileName);
        Long userId = currentUser.id().orElse(null);
        SnapshotRow row = transaction.execute(status -> {
            if (snapshots.existsFile(projectId, file.sha256())) {
                throw exists();
            }
            long id;
            try {
                id = snapshots.register(projectId, file.fileName(), file.sha256(), file.sizeBytes(),
                        file.serverVersion(), userId);
            } catch (DataIntegrityViolationException e) {
                // registered at the same moment by someone else (unique project and SHA-256)
                throw exists();
            }
            return snapshots.findRow(id).orElseThrow();
        });
        log.info("Database copy {} registered for project {}", row.id(), projectId);
        return toView(row);
    }

    private static SnapshotView toView(SnapshotRow row) {
        return new SnapshotView(row.id(), row.fileName(), row.serverVersion(), row.sizeBytes(), row.registeredAt(),
                row.registeredBy());
    }

    private static ApiException exists() {
        return new ApiException(ErrorCode.SNAPSHOT_EXISTS, "the same file is already registered for the project");
    }
}
