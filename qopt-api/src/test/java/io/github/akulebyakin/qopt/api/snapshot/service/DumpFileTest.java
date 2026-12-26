package io.github.akulebyakin.qopt.api.snapshot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.testsupport.SnapshotFolder;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.replay.snapshot.DumpHeader;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DumpFileTest {

    @TempDir
    Path folder;

    @Test
    void aCustomFormatDumpIsMeasured() throws Exception {
        byte[] content = SnapshotFolder.header("17.6");
        Files.write(folder.resolve("shop.dump"), content);

        DumpFile file = DumpFile.inspect(Optional.of(folder), " shop.dump ");

        assertThat(file.fileName()).isEqualTo("shop.dump");
        assertThat(file.serverVersion()).isEqualTo("17.6");
        assertThat(file.sizeBytes()).isEqualTo(content.length);
        assertThat(file.sha256()).isEqualTo(HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(content)));
    }

    /** DEF-48 (#387): the folder's dumps are listed, so nobody has to type an exact file name. */
    @Test
    void dumpsOfTheFolderAreListedNewestFirst() throws Exception {
        Path old = Files.write(folder.resolve("old.dump"), SnapshotFolder.header("17.6"));
        Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.fromMillis(1_000));
        Files.write(folder.resolve("new.dump"), SnapshotFolder.header("18.0"));
        Files.writeString(folder.resolve("notes.txt"), "not a dump");
        Files.createSymbolicLink(folder.resolve("link.dump"), old);

        assertThat(DumpFile.files(Optional.of(folder))).extracting(SnapshotCatalog.FolderFile::fileName)
                .containsExactly("new.dump", "old.dump");
        assertThat(DumpFile.files(Optional.of(folder)).getLast().sizeBytes()).isEqualTo(Files.size(old));
        assertThat(DumpFile.files(Optional.empty())).isEmpty();
        assertThat(DumpFile.files(Optional.of(folder.resolve("missing")))).isEmpty();
    }

    @Test
    void anUploadedFileIsShownWithANameAScenarioCanUse() {
        assertThat(DumpFile.displayName("shop.dump")).isEqualTo("shop.dump");
        assertThat(DumpFile.displayName(" C:\\copies\\my shop (1).dump ")).isEqualTo("my-shop-1-.dump");
        assertThat(DumpFile.displayName("../../.hidden.dump")).isEqualTo("hidden.dump");
        assertThat(DumpFile.displayName("копия.dump")).isEqualTo("copy.dump");
        assertThat(DumpFile.displayName("x".repeat(250) + ".dump")).hasSize(200).endsWith("x.dump");
    }

    @Test
    void withoutAFolderNothingIsInTheFolder() {
        expect(Optional.empty(), "shop.dump", ErrorCode.SNAPSHOT_NOT_IN_FOLDER);
    }

    @Test
    void onlyPlainFileNamesOfRegularFilesInTheFolderAreAccepted() throws Exception {
        Files.createDirectory(folder.resolve("dir.dump"));
        Files.write(folder.resolve("target.dump"), SnapshotFolder.header("18.0"));
        Files.createSymbolicLink(folder.resolve("link.dump"), folder.resolve("target.dump"));
        for (String name : new String[] {"", null, "../shop.dump", "a/b.dump", ".hidden", "missing.dump", "dir.dump",
                "link.dump", "x".repeat(256)}) {
            expect(Optional.of(folder), name, ErrorCode.SNAPSHOT_NOT_IN_FOLDER);
        }
    }

    @Test
    void aRelativeFolderWorks() throws Exception {
        Path relative = Path.of("").toAbsolutePath().relativize(folder);
        Files.write(folder.resolve("rel.dump"), SnapshotFolder.header("18.0"));

        assertThat(DumpFile.inspect(Optional.of(relative), "rel.dump").serverVersion()).isEqualTo("18.0");
    }

    /**
     * Folders written relative to the working directory: a missing file is V-16, not a NullPointerException (found by
     * SpotBugs in the retired platform, NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE; its test moved here in step B11).
     */
    @ParameterizedTest
    @ValueSource(strings = {".", "./", "dumps/.."})
    void aMissingFileInARelativeFolderIsNotInTheFolder(String relative) {
        expect(Optional.of(Path.of(relative)), "no-such-copy.dump", ErrorCode.SNAPSHOT_NOT_IN_FOLDER);
        expect(Optional.of(Path.of(relative)), "../pom.xml", ErrorCode.SNAPSHOT_NOT_IN_FOLDER);
    }

    @Test
    void otherFilesAreNotADump() throws Exception {
        Files.writeString(folder.resolve("plain.sql"), "SELECT 1;");
        Files.write(folder.resolve("empty.dump"), new byte[0]);
        Files.write(folder.resolve("cut.dump"), java.util.Arrays.copyOf(SnapshotFolder.header("18.0"), 20));
        byte[] directory = SnapshotFolder.header("18.0");
        directory[10] = 5; // format: directory archive, not custom
        Files.write(folder.resolve("directory.dump"), directory);
        for (String name : new String[] {"plain.sql", "empty.dump", "cut.dump", "directory.dump"}) {
            expect(Optional.of(folder), name, ErrorCode.SNAPSHOT_FORMAT);
        }
    }

    @Test
    void versionsOutsideNineToEighteenAreRefused() throws Exception {
        Files.write(folder.resolve("old.dump"), SnapshotFolder.header("8.4"));
        Files.write(folder.resolve("new.dump"), SnapshotFolder.header("19.1"));

        expect(Optional.of(folder), "old.dump", ErrorCode.SNAPSHOT_VERSION);
        expect(Optional.of(folder), "new.dump", ErrorCode.SNAPSHOT_VERSION);
    }

    @Test
    void anOlderArchiveVersionStoresTheCompressionAsInteger() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("PGDMP".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] {1, 14, 0, 4, 8, 1});
        writeInt(out, -1); // compression level (archive 1.14 and earlier)
        for (int i = 0; i < 7; i++) {
            writeInt(out, 0);
        }
        writeString(out, "db");
        writeString(out, "9.6.24");

        var info = DumpHeader.read(new ByteArrayInputStream(out.toByteArray())).orElseThrow();

        assertThat(info.serverVersion()).isEqualTo("9.6");
        assertThat(info.serverMajor()).isEqualTo(9);
    }

    @Test
    void anArchiveWithoutServerVersionOrWithAnUnreadableOneIsNotADump() throws Exception {
        assertThat(DumpHeader.read(new ByteArrayInputStream(header(-1)))).isEmpty();
        assertThat(DumpHeader.read(new ByteArrayInputStream(headerWithVersion("unknown")))).isEmpty();
    }

    /** Header whose server version string has the given length (-1 = null string). */
    private static byte[] header(int versionLength) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("PGDMP".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] {1, 16, 0, 4, 8, 1, 0});
        for (int i = 0; i < 7; i++) {
            writeInt(out, 0);
        }
        writeString(out, "db");
        writeInt(out, versionLength);
        return out.toByteArray();
    }

    private static byte[] headerWithVersion(String version) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("PGDMP".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] {1, 16, 0, 4, 8, 1, 0});
        for (int i = 0; i < 7; i++) {
            writeInt(out, 0);
        }
        writeString(out, "db");
        writeString(out, version);
        return out.toByteArray();
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write(value < 0 ? 1 : 0);
        int abs = Math.abs(value);
        for (int i = 0; i < 4; i++) {
            out.write((abs >> (8 * i)) & 0xFF);
        }
    }

    private static void writeString(ByteArrayOutputStream out, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeInt(out, bytes.length);
        out.writeBytes(bytes);
    }

    private static void expect(Optional<Path> folder, String name, ErrorCode code) {
        assertThatThrownBy(() -> DumpFile.inspect(folder, name)).as(String.valueOf(name))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(code));
    }
}
