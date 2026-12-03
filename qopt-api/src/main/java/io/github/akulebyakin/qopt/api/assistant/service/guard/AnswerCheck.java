package io.github.akulebyakin.qopt.api.assistant.service.guard;

import java.util.regex.Pattern;

/**
 * Post-processing of a model answer (ADR 0046). The answer is shown as text and never run: the platform has no path
 * from an answer to the database, and a suggestion exists only through the analysis and the verification flow. This
 * class only reports what the answer contains, for the response and the metrics:
 * <ul>
 *   <li>{@link #containsSql}: a statement keyword at the start of a line or of a code block, so the interface can say
 *       "advice only, not run";</li>
 *   <li>{@link #changesData}: a data- or schema-changing statement other than {@code CREATE INDEX}, which gets an
 *       explicit warning in the response.</li>
 * </ul>
 */
public final class AnswerCheck {

    private static final Pattern SQL = Pattern.compile(
            "(?im)^\\s*(?:```\\s*sql\\s*$|(?:select|with|create|alter|drop|insert|update|delete|truncate|explain)\\b)");
    private static final Pattern CHANGING = Pattern.compile(
            "(?im)^\\s*(?:drop|alter|insert|update|delete|truncate|grant|revoke|create\\s+(?!(?:unique\\s+)?index\\b))\\b");

    private AnswerCheck() {
    }

    /** The answer's flags. */
    public record Flags(boolean containsSql, boolean changesData) {
    }

    public static Flags of(String answer) {
        if (answer == null) {
            return new Flags(false, false);
        }
        return new Flags(SQL.matcher(answer).find(), CHANGING.matcher(answer).find());
    }
}
