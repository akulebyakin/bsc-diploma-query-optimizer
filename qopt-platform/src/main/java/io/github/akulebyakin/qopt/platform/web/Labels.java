package io.github.akulebyakin.qopt.platform.web;

import java.text.NumberFormat;
import java.util.Locale;

import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;

import org.springframework.stereotype.Component;

/**
 * Interface words for database codes (glossary of UX specification section 1) and number formats, used by the
 * templates as {@code ${@labels...}}. Problem titles and summaries are built from the stored evidence because the
 * analysis stores no free-text title.
 */
@Component("labels")
public class Labels {

    /** Label, chip tone and icon of a code. */
    public record Chip(String label, String tone, String icon) {
    }

    public String problemTypeShort(String type) {
        return "N_PLUS_ONE".equals(type) ? "N+1" : "Full table scan";
    }

    public String problemTypeLong(String type) {
        return "N_PLUS_ONE".equals(type) ? "Repeated queries (N+1)" : "Full table scan";
    }

    public Chip problemType(String type) {
        return "N_PLUS_ONE".equals(type) ? new Chip("N+1", "nplusone", "repeat")
                : new Chip("Full table scan", "fullscan", "table");
    }

    public Chip problemStatus(String status) {
        return "NOT_DETECTED".equals(status) ? new Chip("Not found in the latest analysis", "neutral", "circle-minus")
                : new Chip("Open", "neutral", "circle");
    }

    /** Title of a problem, e.g. "Repeated queries on visits" or "Full scan of owners". */
    public String title(ProblemBrowser.Row row) {
        if (row.nPlusOne()) {
            return row.table() == null ? "Repeated queries" : "Repeated queries on " + row.table();
        }
        return row.table() == null ? "Full table scan" : "Full scan of " + row.table();
    }

    /** One-line summary, e.g. "14 repeated queries per request" or "about 100,000 rows read". */
    public String summary(ProblemBrowser.Row row) {
        if (row.nPlusOne()) {
            return row.repeatMax() + " repeated queries per request";
        }
        return "about " + count(Math.round(row.tableRows())) + " rows read";
    }

    public String kind(String kind) {
        return switch (kind) {
            case "CREATE_INDEX" -> "Add index";
            case "N_PLUS_ONE_FIX" -> "Fix repeated queries";
            case "QUERY_REWRITE" -> "Rewrite query";
            default -> kind;
        };
    }

    /** Chip of a suggestion: the verdict once tested (decision D4), otherwise the status. */
    public Chip suggestion(ProblemBrowser.Suggestion s) {
        if ("ACCEPTED".equals(s.status())) {
            return new Chip("Accepted", "success", "circle-check");
        }
        if ("REJECTED".equals(s.status())) {
            return new Chip("Rejected", "neutral", "circle-x");
        }
        if (s.verdict() != null) {
            return verdict(s.verdict());
        }
        return new Chip("Not tested", "neutral", "circle");
    }

    public Chip verdict(String verdict) {
        return switch (verdict) {
            case "IMPROVES" -> new Chip("Improves", "success", "check");
            case "NEUTRAL" -> new Chip("No meaningful effect", "neutral", "equal");
            case "DEGRADES" -> new Chip("Makes it worse", "danger", "arrow-up");
            default -> new Chip("Inconclusive", "warning", "circle-help");
        };
    }

    /**
     * Verdict sentence of UX specification 5.9. Inconclusive has two: the baseline varied more than the limit, or
     * the interval is too wide.
     */
    public String verdictSentence(String verdict, double baselineCv, double cvLimit) {
        return switch (verdict) {
            case "IMPROVES" -> "The change makes the query faster, and the measurements are consistent enough to be sure.";
            case "NEUTRAL" -> "The change does not make a noticeable difference: less than 5% faster or slower.";
            case "DEGRADES" -> "The change makes the query slower. Do not apply it.";
            default -> baselineCv > cvLimit ? "The measurements varied too much to decide."
                    : "The result is not certain enough to decide.";
        };
    }

    /** Suggestion status words of the glossary (section 1). */
    public Chip recommendationStatus(String status) {
        return switch (status) {
            case "VERIFIED" -> new Chip("Tested", "info", "flask-conical");
            case "ACCEPTED" -> new Chip("Accepted", "success", "circle-check");
            case "REJECTED" -> new Chip("Rejected", "neutral", "circle-x");
            default -> new Chip("Not tested", "neutral", "circle");
        };
    }

    /** Verification status words (SCR-08, SCR-11). */
    public Chip verificationStatus(String status) {
        return switch (status) {
            case "QUEUED" -> new Chip("Queued", "neutral", "circle");
            case "RUNNING" -> new Chip("Running", "info", "loader-circle");
            case "DONE" -> new Chip("Finished", "success", "circle-check");
            case "FAILED" -> new Chip("Failed", "danger", "circle-x");
            case "REFUSED" -> new Chip("Not started", "warning", "triangle-alert");
            default -> new Chip(status, "neutral", null);
        };
    }

    /** Role names of section 3.3. */
    public String role(String code) {
        return ShellFactory.label(code);
    }

    public String ms(double nanos) {
        return Charts.ms(nanos);
    }

    public String ratio(double value) {
        return String.format(Locale.ENGLISH, "%.2f", value);
    }

    public String speedup(double value) {
        return value >= 1 ? String.format(Locale.ENGLISH, "%.1fx faster", value)
                : String.format(Locale.ENGLISH, "%.1fx slower", 1 / value);
    }

    public String decimal(double value) {
        return String.format(Locale.ENGLISH, value == Math.rint(value) ? "%.0f" : "%.1f", value);
    }

    public String percentOf(double fraction) {
        return String.format(Locale.ENGLISH, "%.0f%%", fraction * 100);
    }

    public String date(java.time.Instant at) {
        return at == null ? "" : java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)
                .withZone(java.time.ZoneId.systemDefault()).format(at);
    }

    public String duration(Long seconds) {
        if (seconds == null) {
            return "";
        }
        return seconds < 60 ? seconds + " s" : (seconds / 60) + " min " + (seconds % 60) + " s";
    }

    public String bytes(long size) {
        double gb = size / 1_073_741_824d;
        return gb >= 1 ? String.format(Locale.ENGLISH, "%.1f GB", gb)
                : String.format(Locale.ENGLISH, "%.0f MB", size / 1_048_576d);
    }

    public String count(long value) {
        return NumberFormat.getIntegerInstance(Locale.ENGLISH).format(value);
    }

    /** Planner estimate of rows, rounded, e.g. "100,010". */
    public String estimate(double rows) {
        return count(Math.round(rows));
    }

    /** Share 0..1 as a whole percent, e.g. "62%"; below 1% shown as "<1%". */
    public String percent(double share) {
        long p = Math.round(share * 100);
        return p == 0 && share > 0 ? "<1%" : p + "%";
    }

    public long percentWidth(double share) {
        return Math.max(0, Math.min(100, Math.round(share * 100)));
    }
}
