package io.github.akulebyakin.qopt.api.snapshot.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.replay.snapshot.DumpHeader;

/**
 * Checks of a file named for registration (ADR 0010), ported from {@code qopt-platform}'s {@code SnapshotService}: a
 * plain file name (no path, no link) directly inside the folder, a custom-format dump header, a supported server
 * version, then the SHA-256 and the size of the whole file.
 *
 * @param fileName      the name as given, stripped
 * @param serverVersion {@code major.minor} of the server the dump came from
 * @param sha256        lower-case hex digest of the file
 */
record DumpFile(String fileName, String serverVersion, long sizeBytes, String sha256) {

    /** Server versions whose dumps the replay's {@code pg_restore} 18 can restore. */
    static final int MIN_MAJOR = 9;
    static final int MAX_MAJOR = 18;
    static final String SUPPORTED = "9.2 to 18";

    private static final int MAX_NAMES = 100;
    private static final int MAX_NAME_LENGTH = 200;

    /** One path element of letters, digits, dot, underscore and hyphen, not starting with a dot. */
    private static final Pattern FILE_NAME = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,254}$");

    /**
     * Inspects {@code fileName} inside {@code folder}.
     *
     * @throws ApiException {@code SNAPSHOT_NOT_IN_FOLDER} (V-16: no such plain file, or no folder configured),
     *                      {@code SNAPSHOT_FORMAT} (V-12: not a custom-format dump or unreadable),
     *                      {@code SNAPSHOT_VERSION} (ERR-15: server version outside {@value #SUPPORTED})
     */
    static DumpFile inspect(Optional<Path> folder, String fileName) {
        String name = fileName == null ? "" : fileName.strip();
        Path dir = folder.orElseThrow(() -> new ApiException(ErrorCode.SNAPSHOT_NOT_IN_FOLDER,
                "no folder for database copies is configured (QOPT_SNAPSHOT_DIR)"));
        if (!FILE_NAME.matcher(name).matches()) {
            throw notInFolder();
        }
        // absolute first: a relative folder such as "." normalizes to an empty path whose files have no parent
        Path base = dir.toAbsolutePath().normalize();
        Path file = base.resolve(name).normalize();
        if (!base.equals(file.getParent()) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw notInFolder();
        }
        return read(file, name);
    }

    /**
     * Checks and hashes a file that is already known to be inside a folder of this service.
     *
     * @param name the name to show
     * @throws ApiException {@code SNAPSHOT_FORMAT} or {@code SNAPSHOT_VERSION}, see {@link #inspect}
     */
    static DumpFile read(Path file, String name) {
        DumpHeader.Info header = header(file);
        try (DigestInputStream in = new DigestInputStream(Files.newInputStream(file),
                MessageDigest.getInstance("SHA-256"))) {
            long size = in.transferTo(OutputStream.nullOutputStream());
            return new DumpFile(name, header.serverVersion(), size,
                    HexFormat.of().formatHex(in.getMessageDigest().digest()));
        } catch (IOException | NoSuchAlgorithmException e) {
            throw notADump();
        }
    }

    /**
     * The archive header at the beginning of a file, which may still be incomplete.
     *
     * @throws ApiException {@code SNAPSHOT_FORMAT} or {@code SNAPSHOT_VERSION}, see {@link #inspect}
     */
    static DumpHeader.Info header(Path file) {
        DumpHeader.Info header;
        try (InputStream in = Files.newInputStream(file)) {
            header = DumpHeader.read(in).orElseThrow(DumpFile::notADump);
        } catch (IOException e) {
            throw notADump();
        }
        if (header.serverMajor() < MIN_MAJOR || header.serverMajor() > MAX_MAJOR) {
            throw new ApiException(ErrorCode.SNAPSHOT_VERSION,
                    "dump of server version " + header.serverVersion() + "; supported: " + SUPPORTED);
        }
        return header;
    }

    /**
     * The name an uploaded file is shown with: the last path element, other characters than those of a file of the
     * server folder replaced by {@code -}, so that scenario files can name it (ADR 0042).
     */
    static String displayName(String given) {
        String name = given.strip().replaceFirst("^.*[/\\\\]", "").replaceAll("[^A-Za-z0-9._-]+", "-")
                .replaceFirst("^[._-]+", "");
        name = name.isEmpty() || name.equals("dump") ? "copy.dump" : name;
        return name.length() <= MAX_NAME_LENGTH ? name : name.substring(name.length() - MAX_NAME_LENGTH);
    }

    /** The custom-format dumps in the folder, newest first; at most {@value #MAX_NAMES}. */
    static List<SnapshotCatalog.FolderFile> files(Optional<Path> folder) {
        if (folder.isEmpty()) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder.get())) {
            return files.filter(DumpFile::isDump)
                    .sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed())
                    .limit(MAX_NAMES)
                    .map(p -> new SnapshotCatalog.FolderFile(String.valueOf(p.getFileName()), p.toFile().length()))
                    .toList();
        } catch (IOException e) {
            // an unreadable folder: the page shows its path without files
            return List.of();
        }
    }

    private static boolean isDump(Path file) {
        if (!FILE_NAME.matcher(String.valueOf(file.getFileName())).matches()
                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try (InputStream in = Files.newInputStream(file)) {
            return DumpHeader.read(in).isPresent();
        } catch (IOException e) {
            return false;
        }
    }

    private static ApiException notInFolder() {
        return new ApiException(ErrorCode.SNAPSHOT_NOT_IN_FOLDER, "no such file in the folder for database copies");
    }

    private static ApiException notADump() {
        return new ApiException(ErrorCode.SNAPSHOT_FORMAT, "not a custom-format dump (pg_dump -Fc)");
    }
}
