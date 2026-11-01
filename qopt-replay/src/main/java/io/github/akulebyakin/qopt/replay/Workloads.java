package io.github.akulebyakin.qopt.replay;

import java.util.Locale;

final class Workloads {

    private Workloads() {
    }

    /** The MVP replays SELECT statements only (ADR 0005). */
    static void requireSelect(String sql) {
        String s = sql.stripLeading().toLowerCase(Locale.ROOT);
        if (!s.startsWith("select")) {
            throw new ReplayRefusedException("only SELECT statements are replayed in the MVP: " + sql);
        }
    }
}
