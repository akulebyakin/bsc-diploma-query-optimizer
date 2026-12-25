package io.github.akulebyakin.qopt.api.snapshot.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Files of the upload folder (ADR 0078). An unfinished upload is {@code <id>.part} with {@code <id>.json} beside it,
 * so it survives a restart of the service; a finished one is {@code <id>.dump}. The length of the part file is the
 * offset of the next part.
 */
@Component
class UploadStore {

    private static final Logger log = LoggerFactory.getLogger(UploadStore.class);

    private static final String PART = ".part";
    private static final String META = ".json";
    private static final String DUMP = ".dump";
    private static final int BUFFER = 64 * 1024;

    /** What the browser said about the file; the same file by the same user continues its upload. */
    record Meta(long projectId, long userId, String fileName, long sizeBytes, long lastModified) {
    }

    private final SnapshotProperties properties;
    private final JsonMapper json;
    private final Clock clock;
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();

    UploadStore(SnapshotProperties properties, JsonMapper json, Clock clock) {
        this.properties = properties;
        this.json = json;
        this.clock = clock;
    }

    /**
     * The unfinished upload of the same file, or a new one.
     *
     * @throws ApiException {@code SNAPSHOT_TOO_LARGE} or {@code SNAPSHOT_NO_SPACE}
     */
    synchronized SnapshotUpload start(Meta meta) {
        Path folder = folder();
        long max = properties.maxUploadSize().toBytes();
        if (meta.sizeBytes() > max) {
            throw new ApiException(ErrorCode.SNAPSHOT_TOO_LARGE, "the largest upload is " + max + " bytes",
                    Map.of("maxBytes", max));
        }
        try {
            long reserved = 0;
            for (UUID id : unfinished(folder)) {
                Optional<Meta> other = meta(id);
                if (other.isEmpty()) {
                    continue;
                }
                if (other.get().equals(meta)) {
                    return view(id, meta);
                }
                reserved += Math.max(0, other.get().sizeBytes() - length(id));
            }
            long free = Files.getFileStore(folder).getUsableSpace();
            if (free - reserved - meta.sizeBytes() < properties.minFreeSpace().toBytes()) {
                log.warn("Upload of {} bytes refused: {} bytes free, {} reserved", meta.sizeBytes(), free, reserved);
                throw noSpace();
            }
            UUID id = UUID.randomUUID();
            Files.createFile(file(id, PART));
            Files.write(file(id, META), json.writeValueAsBytes(meta), StandardOpenOption.CREATE_NEW);
            return view(id, meta);
        } catch (IOException e) {
            throw new UncheckedIOException("upload folder " + folder, e);
        }
    }

    /**
     * Appends one part. What arrived before a broken connection stays, so the next part continues from there.
     *
     * @throws ApiException {@code NOT_FOUND}, {@code SNAPSHOT_UPLOAD_OFFSET} (not the next byte, or another part is
     *                      being written), {@code VALIDATION_FAILED} (part too long), {@code SNAPSHOT_NO_SPACE}
     */
    SnapshotUpload append(long projectId, long userId, UUID id, long offset, InputStream body) {
        Meta meta = require(projectId, userId, id);
        if (!busy.add(id)) {
            throw offsetConflict(id);
        }
        try {
            if (length(id) != offset) {
                throw offsetConflict(id);
            }
            long limit = Math.min(properties.partSize().toBytes(), meta.sizeBytes() - offset);
            try (FileChannel out = FileChannel.open(file(id, PART), StandardOpenOption.WRITE)) {
                out.position(offset);
                copy(body, out, offset, limit);
            }
            return view(id, meta);
        } catch (IOException e) {
            throw new UncheckedIOException("upload " + id, e);
        } finally {
            busy.remove(id);
        }
    }

    private void copy(InputStream body, FileChannel out, long offset, long limit) throws IOException {
        byte[] buffer = new byte[BUFFER];
        long written = 0;
        while (true) {
            int read;
            try {
                read = body.read(buffer);
            } catch (IOException e) {
                // the browser went away; nobody reads this answer, and the bytes so far are kept
                throw new ApiException(ErrorCode.MALFORMED_REQUEST, "the part broke off");
            }
            if (read < 0) {
                return;
            }
            written += read;
            if (written > limit) {
                out.truncate(offset);
                throw new ApiException(ErrorCode.VALIDATION_FAILED, "the part is longer than " + limit + " bytes");
            }
            ByteBuffer bytes = ByteBuffer.wrap(buffer, 0, read);
            try {
                while (bytes.hasRemaining()) {
                    out.write(bytes);
                }
            } catch (IOException e) {
                log.warn("A part of an upload could not be written", e);
                throw noSpace();
            }
        }
    }

    /**
     * The complete file of an upload; {@link #keep} or {@link #cancel} ends the upload.
     *
     * @throws ApiException {@code NOT_FOUND}, or {@code SNAPSHOT_UPLOAD_OFFSET} when bytes are missing
     */
    Finished finished(long projectId, long userId, UUID id) {
        Meta meta = require(projectId, userId, id);
        if (busy.contains(id) || length(id) != meta.sizeBytes()) {
            throw offsetConflict(id);
        }
        return new Finished(file(id, PART), meta.fileName(), id + DUMP);
    }

    /** A complete upload: its file, the name to show and the name the file gets when it is kept. */
    record Finished(Path file, String fileName, String storedName) {
    }

    /** Turns a complete upload into a stored copy. */
    void keep(UUID id) {
        try {
            Files.move(file(id, PART), file(id, DUMP), StandardCopyOption.ATOMIC_MOVE);
            Files.deleteIfExists(file(id, META));
        } catch (IOException e) {
            throw new UncheckedIOException("upload " + id, e);
        }
    }

    /** The bytes that have arrived so far. */
    Path partFile(UUID id) {
        return file(id, PART);
    }

    /** Checks that the upload is the user's own, for {@link #cancel}. */
    void requireOwn(long projectId, long userId, UUID id) {
        require(projectId, userId, id);
    }

    /** Removes an upload with everything that has arrived. */
    void cancel(UUID id) {
        delete(file(id, PART));
        delete(file(id, META));
    }

    /** Removes the file of a deleted copy; the clean-up tries again if it fails. */
    void deleteStored(String storedName) {
        properties.uploadFolder().ifPresent(folder -> delete(folder.resolve(storedName)));
    }

    /** Removes unfinished uploads without a new part for {@code uploadTtl} and old files that no copy refers to. */
    void cleanUp(Set<String> storedNames) {
        Optional<Path> folder = properties.uploadFolder().filter(Files::isDirectory);
        if (folder.isEmpty()) {
            return;
        }
        Instant before = clock.instant().minus(properties.uploadTtl());
        try (Stream<Path> files = Files.list(folder.get())) {
            files.filter(file -> isLeftover(file, before, storedNames)).toList().forEach(file -> {
                log.info("Removing leftover {} of the upload folder", file.getFileName());
                delete(file);
            });
        } catch (IOException e) {
            log.warn("The upload folder could not be cleaned", e);
        }
    }

    private static boolean isLeftover(Path file, Instant before, Set<String> storedNames) {
        String name = String.valueOf(file.getFileName());
        try {
            if (name.endsWith(META)) {
                // goes with its part, whose time is that of the last bytes
                Path part = file.resolveSibling(name.substring(0, name.length() - META.length()) + PART);
                return isOlder(Files.exists(part) ? part : file, before);
            }
            return (name.endsWith(PART) || name.endsWith(DUMP) && !storedNames.contains(name))
                    && isOlder(file, before);
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isOlder(Path file, Instant before) throws IOException {
        return Files.getLastModifiedTime(file).toInstant().isBefore(before);
    }

    private Meta require(long projectId, long userId, UUID id) {
        return meta(id).filter(m -> m.projectId() == projectId && m.userId() == userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "no upload " + id));
    }

    private Optional<Meta> meta(UUID id) {
        Path file = file(id, META);
        if (!Files.isRegularFile(file) || !Files.isRegularFile(file(id, PART))) {
            return Optional.empty();
        }
        try {
            return Optional.of(json.readValue(Files.readAllBytes(file), Meta.class));
        } catch (IOException | JacksonException e) {
            log.warn("Upload {} has no readable description", id, e);
            return Optional.empty();
        }
    }

    private static List<UUID> unfinished(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> String.valueOf(file.getFileName())).filter(name -> name.endsWith(META))
                    .map(name -> name.substring(0, name.length() - META.length()))
                    .filter(name -> name.length() == 36).map(UUID::fromString).toList();
        }
    }

    private SnapshotUpload view(UUID id, Meta meta) {
        return new SnapshotUpload(id, meta.fileName(), meta.sizeBytes(), length(id), properties.partSize().toBytes());
    }

    private long length(UUID id) {
        try {
            return Files.size(file(id, PART));
        } catch (IOException e) {
            throw new ApiException(ErrorCode.NOT_FOUND, "no upload " + id);
        }
    }

    private Path file(UUID id, String suffix) {
        return folder().resolve(id + suffix);
    }

    private Path folder() {
        return properties.uploadFolder().orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                "uploads are off (QOPT_SNAPSHOT_UPLOAD_DIR)"));
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("{} could not be deleted", file.getFileName(), e);
        }
    }

    private ApiException offsetConflict(UUID id) {
        return new ApiException(ErrorCode.SNAPSHOT_UPLOAD_OFFSET, "the next part starts at the given offset",
                Map.of("offset", length(id)));
    }

    private static ApiException noSpace() {
        return new ApiException(ErrorCode.SNAPSHOT_NO_SPACE, "not enough free disk space on the server");
    }
}
