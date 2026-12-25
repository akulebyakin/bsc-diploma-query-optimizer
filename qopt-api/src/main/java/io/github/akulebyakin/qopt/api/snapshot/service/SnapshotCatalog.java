package io.github.akulebyakin.qopt.api.snapshot.service;

import java.util.List;

/**
 * Database copies of a project and whether this server has a folder to add more from (schema {@code SnapshotList}).
 *
 * @param files dump files of the folder that the project does not have yet, newest first; empty for a user who may not
 *              add one
 */
public record SnapshotCatalog(List<SnapshotView> items, boolean folderConfigured, List<String> files) {

    public SnapshotCatalog {
        items = List.copyOf(items);
        files = List.copyOf(files);
    }
}
