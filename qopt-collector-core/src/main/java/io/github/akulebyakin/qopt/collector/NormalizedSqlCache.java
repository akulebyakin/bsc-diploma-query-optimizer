package io.github.akulebyakin.qopt.collector;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Remembers the normalized form of the statements an application repeats, so that a text is lexed once and not on
 * every execution (NFR1). Bounded: when it is full, or for a very long text, the statement is normalized each time.
 * An application that writes values into its SQL text fills it with texts that never return; it then works as without
 * the cache. The original text stays in the memory of the application, which holds it anyway.
 */
final class NormalizedSqlCache {

    static final int MAX_ENTRIES = 1_000;
    static final int MAX_LENGTH = 5_000;

    private final ConcurrentMap<String, String> normalized = new ConcurrentHashMap<>();

    String normalize(String sql) {
        if (sql.length() > MAX_LENGTH) {
            return SqlNormalizer.normalize(sql);
        }
        String known = normalized.get(sql);
        if (known != null) {
            return known;
        }
        String result = SqlNormalizer.normalize(sql);
        if (normalized.size() < MAX_ENTRIES) {
            normalized.put(sql, result);
        }
        return result;
    }

    int size() {
        return normalized.size();
    }
}
