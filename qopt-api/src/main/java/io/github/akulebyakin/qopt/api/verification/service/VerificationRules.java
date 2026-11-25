package io.github.akulebyakin.qopt.api.verification.service;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/** Fixed values of a verification (UX spec SCR-07, ADR 0005, ADR 0006). */
public final class VerificationRules {

    /** Fewest measured runs per variant (V-08). */
    public static final int MIN_REPETITIONS = 10;
    /** Most measured runs per variant (V-08). */
    public static final int MAX_REPETITIONS = 50;
    /** Prefilled number of runs. */
    public static final int DEFAULT_REPETITIONS = 10;
    /** Warm-up runs per variant before the measured runs (ADR 0005, fixed). */
    public static final int WARMUP_RUNS = 3;
    /** Neutral zone of the ratio (ADR 0006). */
    public static final double NEUTRAL_LOWER = 0.95;
    public static final double NEUTRAL_UPPER = 1.05;
    /** Largest coefficient of variation of the baseline for a decided verdict (ADR 0006). */
    public static final double CV_LIMIT = 0.10;
    /** Step of a finished verification on the progress page (SCR-08 shows four steps). */
    public static final int LAST_STEP = 4;

    private VerificationRules() {
    }

    /**
     * Title of a problem: its type and, when known, its endpoint, e.g. "Repeated queries (N+1) in GET /owners". The
     * analysis stores no free-text title.
     */
    public static String problemTitle(ProblemType type, String endpoint) {
        String kind = type == ProblemType.N_PLUS_ONE ? "Repeated queries (N+1)" : "Full table scan";
        return endpoint == null || endpoint.isBlank() ? kind : kind + " in " + endpoint;
    }

    /** True when the statement is not a read query (only SELECT is replayed in the MVP, ADR 0005). */
    public static boolean changesData(String sql) {
        if (sql == null) {
            return true;
        }
        String head = sql.stripLeading();
        while (head.startsWith("(")) {
            head = head.substring(1).stripLeading();
        }
        String lower = head.toLowerCase(java.util.Locale.ROOT);
        return !(startsWithWord(lower, "select") || startsWithWord(lower, "with"));
    }

    private static boolean startsWithWord(String text, String word) {
        return text.startsWith(word) && (text.length() == word.length()
                || !Character.isLetterOrDigit(text.charAt(word.length())) && text.charAt(word.length()) != '_');
    }
}
