package io.github.akulebyakin.qopt.api.agent.service;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * At most {@code perMinute} tool calls per agent key and minute (fixed window, in memory of one API instance, ADR
 * 0063). The platform runs one API instance; with more, the limit applies per instance.
 */
class ToolCallLimit {

    private final int perMinute;
    private final Clock clock;
    private final Map<Long, long[]> windows = new ConcurrentHashMap<>();

    ToolCallLimit(int perMinute, Clock clock) {
        this.perMinute = perMinute;
        this.clock = clock;
    }

    /** Counts a call; 0 when it is allowed, otherwise the seconds until the next minute. */
    long acquire(long keyId) {
        long now = clock.millis();
        long minute = now / 60_000;
        long[] window = windows.compute(keyId, (k, w) -> {
            if (w == null || w[0] != minute) {
                return new long[] {minute, 1};
            }
            w[1]++;
            return w;
        });
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(e -> e.getValue()[0] != minute);
        }
        return window[1] <= perMinute ? 0 : Math.max(1, ((minute + 1) * 60_000 - now + 999) / 1000);
    }

    int perMinute() {
        return perMinute;
    }
}
