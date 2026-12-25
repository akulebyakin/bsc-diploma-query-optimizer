package io.github.akulebyakin.qopt.api.snapshot.web;

import java.time.ZoneOffset;

import io.github.akulebyakin.qopt.api.snapshot.service.SnapshotCatalog;
import io.github.akulebyakin.qopt.api.snapshot.service.SnapshotView;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.Snapshot;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.SnapshotList;

/** Maps service records of the snapshot feature to the contract's DTOs (hand-written, ADR 0021). Times in UTC. */
final class SnapshotMapper {

    private SnapshotMapper() {
    }

    static Snapshot toSnapshot(SnapshotView view) {
        return new Snapshot(view.id(), view.fileName(), view.serverVersion(), view.sizeBytes(),
                view.registeredAt().atOffset(ZoneOffset.UTC), view.registeredBy());
    }

    static SnapshotList toList(SnapshotCatalog catalog) {
        return new SnapshotList(catalog.items().stream().map(SnapshotMapper::toSnapshot).toList(),
                catalog.folderConfigured(), catalog.files());
    }
}
