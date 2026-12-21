package io.github.akulebyakin.qopt.ingest.contact;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Table {@code collector_contact} (V26, ADR 0060): when the collector of a project was last heard from, and requests
 * that still carry the project's replaced key. The API derives the connection state from these times.
 */
@Repository
public class CollectorContactRepository {

    private final JdbcTemplate jdbc;

    CollectorContactRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Records an accepted batch: every batch moves {@code last_seen_at}, a batch with statements also
     * {@code last_data_at}. An accepted batch ends a run of requests with the replaced key.
     */
    public void seen(long projectId, Instant at, boolean withStatements) {
        Timestamp time = Timestamp.from(at);
        Timestamp data = withStatements ? time : null;
        jdbc.update("""
                INSERT INTO collector_contact (project_id, last_seen_at, last_data_at) VALUES (?, ?, ?)
                ON CONFLICT (project_id) DO UPDATE
                   SET last_seen_at = greatest(collector_contact.last_seen_at, excluded.last_seen_at),
                       last_data_at = greatest(collector_contact.last_data_at, excluded.last_data_at),
                       rejected_count = 0""", projectId, time, data);
    }

    /**
     * Counts a request with a key that no project has. Only a key replaced last is recognized (by its digest);
     * any other key changes nothing.
     *
     * @return true when the digest is the replaced key of a project
     */
    public boolean rejected(String digestHex, Instant at) {
        return jdbc.update("""
                UPDATE collector_contact SET last_rejected_at = ?, rejected_count = rejected_count + 1
                 WHERE previous_token_sha256 = ?""",
                Timestamp.from(at), (Object) HexFormat.of().parseHex(digestHex)) > 0;
    }
}
