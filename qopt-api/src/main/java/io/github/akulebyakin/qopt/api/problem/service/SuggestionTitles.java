package io.github.akulebyakin.qopt.api.problem.service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Short title of a suggestion. The worker writes the summary of an N+1 fix as a whole explanation with the place, the
 * numbers and every alternative; lists and buttons need what the fix does (ADR 0091). The change, its alternatives and
 * the place are shown from their own fields.
 */
public final class SuggestionTitles {

    private static final Pattern N_PLUS_ONE = Pattern.compile(
            "N\\+1 on .+? -> ([^.\\s]+)\\.\\S+: up to \\d+ (aggregate queries|statements) per request at .*",
            Pattern.DOTALL);

    private SuggestionTitles() {
    }

    /** The summary itself unless it is the explanation of an N+1 fix. */
    public static String of(String summary) {
        Matcher explanation = summary == null ? null : N_PLUS_ONE.matcher(summary);
        if (explanation == null || !explanation.matches()) {
            return summary;
        }
        String table = explanation.group(1);
        return explanation.group(2).startsWith("aggregate") ? "Read the " + table + " values with one query"
                : "Load " + table + " in batches";
    }
}
