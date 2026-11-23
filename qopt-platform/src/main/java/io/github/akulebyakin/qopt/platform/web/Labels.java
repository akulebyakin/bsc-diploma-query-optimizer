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
            case "IMPROVES" -> new Chip("Improves", "success", "circle-check");
            case "NEUTRAL" -> new Chip("No meaningful effect", "neutral", "circle-minus");
            case "DEGRADES" -> new Chip("Makes it worse", "danger", "circle-x");
            default -> new Chip("Inconclusive", "warning", "triangle-alert");
        };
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
