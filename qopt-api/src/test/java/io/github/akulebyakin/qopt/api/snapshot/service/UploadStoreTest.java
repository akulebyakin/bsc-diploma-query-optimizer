package io.github.akulebyakin.qopt.api.snapshot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import tools.jackson.databind.json.JsonMapper;

/** Files of the upload folder: parts, resuming, limits and the clean-up (ADR 0078). */
class UploadStoreTest {

    static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    static final long PROJECT = 1;
    static final long USER = 5;

    @TempDir
    Path folder;

    @Test
    void partsAreAppendedAndTheSameFileContinuesAfterARestart() throws Exception {
        SnapshotUpload upload = store(0).start(meta("shop.dump", 10));
        store(0).append(PROJECT, USER, upload.id(), 0, bytes("0123"));

        SnapshotUpload again = store(0).start(meta("shop.dump", 10));
        assertThat(again.id()).isEqualTo(upload.id());
        assertThat(again.offset()).isEqualTo(4);
        assertThat(store(0).start(meta("other.dump", 10)).id()).isNotEqualTo(upload.id());

        UploadStore store = store(0);
        store.append(PROJECT, USER, upload.id(), 4, bytes("4567"));
        expect(() -> store.finished(PROJECT, USER, upload.id()), ErrorCode.SNAPSHOT_UPLOAD_OFFSET, Map.of("offset", 8L));
        store.append(PROJECT, USER, upload.id(), 8, bytes("89"));
        UploadStore.Finished finished = store.finished(PROJECT, USER, upload.id());
        store.keep(upload.id());
        assertThat(folder.resolve(finished.storedName())).hasContent("0123456789");
        assertThat(finished.fileName()).isEqualTo("shop.dump");
        assertThat(finished.file()).doesNotExist();
    }

    @Test
    void onlyTheNextPartIsTaken() {
        UploadStore store = store(0);
        UUID id = store.start(meta("shop.dump", 10)).id();
        store.append(PROJECT, USER, id, 0, bytes("0123"));

        expect(() -> store.append(PROJECT, USER, id, 0, bytes("0123")), ErrorCode.SNAPSHOT_UPLOAD_OFFSET,
                Map.of("offset", 4L));
        expect(() -> store.append(PROJECT, USER, id, 5, bytes("x")), ErrorCode.SNAPSHOT_UPLOAD_OFFSET,
                Map.of("offset", 4L));
    }

    @Test
    void aPartLongerThanAllowedOrThanTheFileLeavesNothing() {
        UploadStore store = store(0);
        UUID id = store.start(meta("shop.dump", 6)).id();
        expect(() -> store.append(PROJECT, USER, id, 0, bytes("01234")), ErrorCode.VALIDATION_FAILED, Map.of());
        assertThat(store.append(PROJECT, USER, id, 0, bytes("0123")).offset()).isEqualTo(4);
        expect(() -> store.append(PROJECT, USER, id, 4, bytes("456")), ErrorCode.VALIDATION_FAILED, Map.of());
        assertThat(store.start(meta("shop.dump", 6)).offset()).isEqualTo(4);
    }

    @Test
    void whatArrivedBeforeABrokenConnectionIsKept() {
        UploadStore store = store(0);
        UUID id = store.start(meta("shop.dump", 10)).id();
        InputStream broken = new SequenceInputStream(bytes("012"), new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("connection reset");
            }
        });
        expect(() -> store.append(PROJECT, USER, id, 0, broken), ErrorCode.MALFORMED_REQUEST, Map.of());
        assertThat(store.start(meta("shop.dump", 10)).offset()).isEqualTo(3);
    }

    @Test
    void anUploadBelongsToItsUserAndProject() {
        UploadStore store = store(0);
        UUID id = store.start(meta("shop.dump", 10)).id();
        expect(() -> store.append(PROJECT, 6, id, 0, bytes("0")), ErrorCode.NOT_FOUND, Map.of());
        expect(() -> store.append(2, USER, id, 0, bytes("0")), ErrorCode.NOT_FOUND, Map.of());
        expect(() -> store.requireOwn(PROJECT, 6, id), ErrorCode.NOT_FOUND, Map.of());
        store.cancel(id);
        expect(() -> store.append(PROJECT, USER, id, 0, bytes("0")), ErrorCode.NOT_FOUND, Map.of());
        assertThat(folder).isEmptyDirectory();
    }

    @Test
    void aFileOverTheLimitOrWithoutRoomIsRefusedBeforeTheUpload() {
        expect(() -> store(0).start(meta("big.dump", 101)), ErrorCode.SNAPSHOT_TOO_LARGE, Map.of("maxBytes", 100L));
        expect(() -> store(Long.MAX_VALUE / 2).start(meta("shop.dump", 10)), ErrorCode.SNAPSHOT_NO_SPACE, Map.of());
        assertThat(folder).isEmptyDirectory();
    }

    @Test
    void theCleanUpRemovesAbandonedUploadsAndFilesWithoutACopy() throws Exception {
        UploadStore store = store(0);
        UUID old = store.start(meta("old.dump", 10)).id();
        UUID fresh = store.start(meta("fresh.dump", 10)).id();
        String used = UUID.randomUUID() + ".dump";
        String unused = UUID.randomUUID() + ".dump";
        Files.writeString(folder.resolve(used), "x");
        Files.writeString(folder.resolve(unused), "x");
        FileTime yesterday = FileTime.from(NOW.minus(Duration.ofHours(25)));
        for (String name : List.of(old + ".part", fresh + ".json", used, unused)) {
            Files.setLastModifiedTime(folder.resolve(name), yesterday);
        }
        Files.setLastModifiedTime(folder.resolve(fresh + ".part"), FileTime.from(NOW));

        store.cleanUp(Set.of(used));

        try (Stream<Path> files = Files.list(folder)) {
            assertThat(files.map(file -> file.getFileName().toString()))
                    .containsExactlyInAnyOrder(fresh + ".part", fresh + ".json", used);
        }
    }

    @Test
    void withoutAFolderUploadsAreOff() {
        UploadStore off = new UploadStore(properties("", 0), JsonMapper.builder().build(), Clock.systemUTC());
        expect(() -> off.start(meta("shop.dump", 10)), ErrorCode.NOT_FOUND, Map.of());
        off.cleanUp(Set.of());
    }

    private UploadStore store(long minFree) {
        return new UploadStore(properties(folder.toString(), minFree), JsonMapper.builder().build(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static SnapshotProperties properties(String uploadDir, long minFree) {
        return new SnapshotProperties("", "", uploadDir, DataSize.ofBytes(100), DataSize.ofBytes(4),
                DataSize.ofBytes(minFree), Duration.ofHours(24));
    }

    private static UploadStore.Meta meta(String name, long size) {
        return new UploadStore.Meta(PROJECT, USER, name, size, 1_000);
    }

    private static ByteArrayInputStream bytes(String text) {
        return new ByteArrayInputStream(text.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    private static void expect(Runnable call, ErrorCode code, Map<String, Object> properties) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.properties()).isEqualTo(properties);
        });
    }
}
