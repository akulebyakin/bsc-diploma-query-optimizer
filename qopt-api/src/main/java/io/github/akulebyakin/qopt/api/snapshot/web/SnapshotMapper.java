package io.github.akulebyakin.qopt.api.snapshot.web;

import java.time.ZoneOffset;
import java.util.List;

import io.github.akulebyakin.qopt.api.snapshot.service.SnapshotCatalog;
import io.github.akulebyakin.qopt.api.snapshot.service.SnapshotUpload;
import io.github.akulebyakin.qopt.api.snapshot.service.SnapshotView;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.Snapshot;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.SnapshotFolder;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.SnapshotFolderFile;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.SnapshotList;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.SnapshotUploadInfo;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.SnapshotUploadLimits;

/** Maps service records of the snapshot feature to the contract's DTOs (hand-written, ADR 0021). Times in UTC. */
final class SnapshotMapper {

    private SnapshotMapper() {
    }

    static Snapshot toSnapshot(SnapshotView view) {
        return new Snapshot(view.id(), view.fileName(), view.serverVersion(), view.sizeBytes(),
                view.registeredAt().atOffset(ZoneOffset.UTC), view.registeredBy(),
                view.uploaded());
    }

    static SnapshotList toList(SnapshotCatalog catalog) {
        SnapshotCatalog.Folder folder = catalog.folder();
        SnapshotCatalog.UploadLimits upload = catalog.upload();
        return new SnapshotList(catalog.items().stream().map(SnapshotMapper::toSnapshot).toList(),
                catalog.folderConfigured(),
                folder == null ? List.of()
                        : folder.files().stream().map(SnapshotCatalog.FolderFile::fileName).toList(),
                folder == null ? null : new SnapshotFolder(folder.path(), folder.files().stream()
                        .map(file -> new SnapshotFolderFile(file.fileName(), file.sizeBytes())).toList()),
                upload == null ? null : new SnapshotUploadLimits(upload.maxBytes(), upload.partBytes()));
    }

    static SnapshotUploadInfo toUpload(SnapshotUpload upload) {
        return new SnapshotUploadInfo(upload.id(), upload.fileName(), upload.sizeBytes(), upload.offset(),
                upload.partBytes());
    }
}
