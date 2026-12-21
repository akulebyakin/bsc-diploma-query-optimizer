package io.github.akulebyakin.qopt.replay;

import java.util.Locale;

final class Workloads {

    private Workloads() {
    }

    /**
     * The MVP replays SELECT statements only (ADR 0005), one statement per text: the captured text comes from a
     * collector, and {@code select 1; copy ...} would otherwise run a second statement on the copy (security review
     * 2026-12-21). One trailing {@code ;} is allowed, as in the analysis ({@code JdbcAnalysisDatabase}).
     */
    static void requireSelect(String sql) {
        String s = sql.strip().toLowerCase(Locale.ROOT);
        if (!s.startsWith("select")) {
            throw new ReplayRefusedException("only SELECT statements are replayed in the MVP: " + sql);
        }
        if (s.endsWith(";")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.indexOf(';') >= 0) {
            throw new ReplayRefusedException("only a single statement is replayed: " + sql);
        }
    }
}
