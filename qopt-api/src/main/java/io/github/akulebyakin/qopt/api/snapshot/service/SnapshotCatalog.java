package io.github.akulebyakin.qopt.api.snapshot.service;

import java.util.List;

/**
 * Database copies of a project and the ways to add one more (schema {@code SnapshotList}).
 *
 * @param folderConfigured whether this server has a folder for dumps
 * @param folder           the folder and its files; null without one, and for a user who may not add a copy
 * @param upload           limits of an upload; null when uploads are off, and for a user who may not add a copy
 */
public record SnapshotCatalog(List<SnapshotView> items, boolean folderConfigured, Folder folder, UploadLimits upload) {

    public SnapshotCatalog {
        items = List.copyOf(items);
    }

    /**
     * The server folder.
     *
     * @param path  the folder on the host, where an operator puts the file
     * @param files dump files that the project does not have yet, newest first
     */
    public record Folder(String path, List<FolderFile> files) {

        public Folder {
            files = List.copyOf(files);
        }
    }

    /** A dump file of the server folder. */
    public record FolderFile(String fileName, long sizeBytes) {
    }

    /** Largest file and size of one part, in bytes. */
    public record UploadLimits(long maxBytes, long partBytes) {
    }
}
