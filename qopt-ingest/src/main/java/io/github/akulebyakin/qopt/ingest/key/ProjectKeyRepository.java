package io.github.akulebyakin.qopt.ingest.key;

import java.util.HexFormat;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Finds the project of a key digest; the hot path of every ingest request (ADR 0022). Hits are cached in Redis
 * ({@link #CACHE}, TTL as a fallback); unknown digests are not cached, so random keys cannot fill the cache. The
 * cache key is the hex digest, never the key itself.
 */
@Repository
public class ProjectKeyRepository {

    /** Cache name (ADR 0022); Redis keys carry the prefix {@code qopt:ingest:}. */
    public static final String CACHE = "projectByKeyDigest";

    private final JdbcTemplate jdbc;

    ProjectKeyRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Project id for the SHA-256 digest (lower-case hex) of a key, or {@code null} when no project has it. */
    @Cacheable(cacheNames = CACHE, unless = "#result == null")
    public Long findProjectId(String digestHex) {
        return jdbc.query("SELECT id FROM project WHERE token_sha256 = ?",
                (rs, n) -> rs.getLong(1), (Object) HexFormat.of().parseHex(digestHex))
                .stream().findFirst().orElse(null);
    }

    /**
     * Forgets every cached digest. Called when a key was replaced: the event names the project, not the old digest,
     * and key replacement is rare, so the whole (small) cache is cleared and refilled from the database.
     */
    @CacheEvict(cacheNames = CACHE, allEntries = true)
    public void evictAll() {
        // the annotation does the work
    }
}
