package io.github.akulebyakin.qopt.api.snapshot.service;

import java.util.List;

/** Database copies of a project and whether this server has a folder to add more from (schema {@code SnapshotList}). */
public record SnapshotCatalog(List<SnapshotView> items, boolean folderConfigured) {

    public SnapshotCatalog {
        items = List.copyOf(items);
    }
}
