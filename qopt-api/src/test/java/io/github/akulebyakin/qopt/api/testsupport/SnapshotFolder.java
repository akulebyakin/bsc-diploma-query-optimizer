package io.github.akulebyakin.qopt.api.testsupport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * The folder for database copies of the test JVM ({@code qopt.snapshots.dir}) and files in it: headers of
 * {@code pg_dump -Fc} archives as {@code WriteHead} of PostgreSQL's {@code pg_backup_archiver.c} writes them (archive
 * version 1.16, 4-byte integers), followed by random bytes so that every file has its own SHA-256.
 */
public final class SnapshotFolder {

    private static final Path DIR = create("qopt-api-snapshots");
    private static final Path UPLOADS = create("qopt-api-snapshot-uploads");

    private SnapshotFolder() {
    }

    public static String path() {
        return DIR.toString();
    }

    /** The folder of uploaded files ({@code qopt.snapshots.upload-dir}). */
    public static String uploadPath() {
        return UPLOADS.toString();
    }

    /** A custom-format dump of the given server version (e.g. {@code "18.0"}) under a unique name. */
    public static String dump(String serverVersion) {
        return write("copy-" + UUID.randomUUID() + ".dump", header(serverVersion));
    }

    /** A file that is not a dump (plain SQL). */
    public static String plainSql() {
        return write("copy-" + UUID.randomUUID() + ".sql",
                "-- PostgreSQL database dump\nSELECT 1;\n".getBytes(StandardCharsets.US_ASCII));
    }

    /** A second name for the same content as an existing file (same SHA-256). */
    public static String copyOf(String fileName) {
        try {
            String copy = "same-" + UUID.randomUUID() + ".dump";
            Files.copy(DIR.resolve(fileName), DIR.resolve(copy));
            return copy;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static byte[] header(String serverVersion) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("PGDMP".getBytes(StandardCharsets.US_ASCII));
        out.write(1);   // archive major
        out.write(16);  // archive minor (1.16: compression algorithm as one byte)
        out.write(0);   // revision
        out.write(4);   // integer size
        out.write(8);   // offset size
        out.write(1);   // format: custom
        out.write(0);   // compression algorithm: none
        for (int i = 0; i < 7; i++) {
            writeInt(out, 1); // creation time fields
        }
        writeString(out, "petclinic");
        writeString(out, serverVersion);
        writeString(out, serverVersion);
        out.writeBytes(UUID.randomUUID().toString().getBytes(StandardCharsets.US_ASCII));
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

    private static String write(String name, byte[] content) {
        try {
            Files.write(DIR.resolve(name), content);
            return name;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path create(String prefix) {
        try {
            return Files.createTempDirectory(prefix);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
