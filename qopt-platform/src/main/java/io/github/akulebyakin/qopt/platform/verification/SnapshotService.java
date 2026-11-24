package io.github.akulebyakin.qopt.platform.verification;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * SCR-12 Database copies (ADR 0010, open decision O3): a DBA names a {@code pg_dump -Fc} file in the folder
 * {@code qopt.snapshots.dir} on the platform server; the platform checks the header, computes the SHA-256 and the size
 * and registers it. Nothing is uploaded through the browser.
 */
@Service
public class SnapshotService {

    /** Server versions whose dumps the replay's pg_restore 18 can restore. */
    public static final int MIN_MAJOR = 9;
    public static final int MAX_MAJOR = 18;
    public static final String SUPPORTED = "9.2 to 18";
    private static final Pattern FILE_NAME = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,254}$");

    public record Copy(long id, String fileName, String serverVersion, long sizeBytes, Instant registeredAt,
                       String registeredBy) {
    }

    /** Why a file cannot be registered; {@code messageId} is a message of UX specification 5.11. */
    public static class Rejected extends RuntimeException {
        private final String messageId;
        private final transient Object[] args;

        Rejected(String messageId, Object... args) {
            super(messageId);
            this.messageId = messageId;
            this.args = args;
        }

        public String messageId() {
            return messageId;
        }

        public Object[] args() {
            return args;
        }
    }

    private final JdbcTemplate jdbc;
    private final SnapshotRepository snapshots;
    private final String folder;

    SnapshotService(JdbcTemplate jdbc, SnapshotRepository snapshots, @Value("${qopt.snapshots.dir:}") String folder) {
        this.jdbc = jdbc;
        this.snapshots = snapshots;
        this.folder = folder == null ? "" : folder.strip();
    }

    /** The configured folder, or empty when adding copies is not set up on this server. */
    public Optional<Path> folder() {
        return folder.isEmpty() ? Optional.empty() : Optional.of(Path.of(folder));
    }

    public List<Copy> list(long projectId) {
        return jdbc.query("""
                SELECT s.id, s.file_name, s.server_version, s.size_bytes, s.registered_at, mask_full_name(u.full_name)
                FROM database_snapshot s LEFT JOIN user_account u ON u.id = s.registered_by_user_id
                WHERE s.project_id = ? ORDER BY s.registered_at DESC, s.id DESC""",
                (rs, n) -> new Copy(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4),
                        rs.getTimestamp(5).toInstant(), rs.getString(6)), projectId);
    }

    /**
     * Registers a file of the folder.
     *
     * @throws Rejected V-12 (not a custom-format dump), ERR-14 (already registered), ERR-15 (version not supported),
     *                  V-16 (no such file in the folder) or I-10 (no folder set)
     */
    public long add(long projectId, String fileName, Long userId) {
        Path dir = folder().orElseThrow(() -> new Rejected("I-10"));
        String name = fileName == null ? "" : fileName.strip();
        if (!FILE_NAME.matcher(name).matches()) {
            throw new Rejected("V-16", name);
        }
        // absolute first: a relative folder such as "." normalizes to an empty path whose files have no parent
        Path base = dir.toAbsolutePath().normalize();
        Path file = base.resolve(name).normalize();
        if (!base.equals(file.getParent()) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new Rejected("V-16", name);
        }
        DumpHeader.Info header;
        String sha256;
        long size;
        try (InputStream in = Files.newInputStream(file)) {
            header = DumpHeader.read(in).orElseThrow(() -> new Rejected("V-12"));
        } catch (IOException e) {
            throw new Rejected("V-12");
        }
        if (header.serverMajor() < MIN_MAJOR || header.serverMajor() > MAX_MAJOR) {
            throw new Rejected("ERR-15", header.serverVersion(), SUPPORTED);
        }
        try (DigestInputStream in = new DigestInputStream(Files.newInputStream(file),
                MessageDigest.getInstance("SHA-256"))) {
            size = in.transferTo(java.io.OutputStream.nullOutputStream());
            sha256 = HexFormat.of().formatHex(in.getMessageDigest().digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new Rejected("V-12");
        }
        List<Object[]> existing = jdbc.query("""
                SELECT file_name, registered_at FROM database_snapshot WHERE project_id = ? AND file_sha256 = ?""",
                (rs, n) -> new Object[] {rs.getString(1), rs.getTimestamp(2)}, projectId, sha256);
        if (!existing.isEmpty()) {
            throw new Rejected("ERR-14", existing.getFirst()[0], ((Timestamp) existing.getFirst()[1]).toInstant());
        }
        return snapshots.register(projectId, name, sha256, size, header.serverVersion(), userId);
    }
}
