package io.github.akulebyakin.qopt.worker.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The answer format of the assistant and the checks before anything is stored (ADR 0027):
 * <pre>
 * {"explanation": "...", "candidates": [{"kind": "CREATE_INDEX", "sql": "CREATE INDEX ..."},
 *                                       {"kind": "QUERY_REWRITE", "sql": "select ..."}]}
 * </pre>
 * An answer in another shape is {@code INVALID}; a candidate that is not a single {@code CREATE INDEX} on the scanned
 * table or a single {@code SELECT} is {@code UNSAFE}, and the whole answer is then not used.
 */
public record AssistantAnswer(String outcome, String note, String explanation, List<Candidate> candidates) {

    public static final String USED = "USED";
    public static final String NO_ANSWER = "NO_ANSWER";
    public static final String INVALID = "INVALID";
    public static final String UNSAFE = "UNSAFE";

    static final int MAX_CANDIDATES = 3;
    static final int MAX_EXPLANATION = 4000;
    static final int MAX_SQL = 10_000;

    private static final Pattern CREATE_INDEX = Pattern.compile(
            "^\\s*create\\s+(?:unique\\s+)?index\\s+(?:concurrently\\s+)?(?:if\\s+not\\s+exists\\s+)?"
                    + "(?:\"?[A-Za-z_][A-Za-z0-9_$]*\"?\\s+)?on\\s+(?:only\\s+)?"
                    + "(?:\"?([A-Za-z_][A-Za-z0-9_$]*)\"?\\.)?\"?([A-Za-z_][A-Za-z0-9_$]*)\"?\\s*(?:using\\s+\\w+\\s*)?\\(",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SELECT = Pattern.compile("^\\s*(?:select|with)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WRITING = Pattern.compile(
            "\\b(?:insert|update|delete|merge|drop|alter|truncate|grant|revoke|copy|call|do|create|vacuum|lock)\\b",
            Pattern.CASE_INSENSITIVE);

    /** One proposed change, already checked. */
    public record Candidate(String kind, String sql) {
    }

    public AssistantAnswer {
        candidates = List.copyOf(candidates);
    }

    static AssistantAnswer none(String outcome, String note) {
        return new AssistantAnswer(outcome, note, null, List.of());
    }

    /**
     * @param table the table the problem's full scan reads; an index candidate must be on it
     */
    static AssistantAnswer check(String text, String schema, String table, JsonMapper json) {
        JsonNode root;
        try {
            root = json.readTree(text);
        } catch (JacksonException e) {
            return none(INVALID, "the answer is not JSON");
        }
        if (root == null || !root.isObject()) {
            return none(INVALID, "the answer is not a JSON object");
        }
        for (var names = root.propertyNames().iterator(); names.hasNext(); ) {
            String name = names.next();
            if (!"explanation".equals(name) && !"candidates".equals(name)) {
                return none(INVALID, "unknown member " + name);
            }
        }
        JsonNode explanation = root.path("explanation");
        if (!explanation.isString() || explanation.asString().isBlank()
                || explanation.asString().length() > MAX_EXPLANATION) {
            return none(INVALID, "explanation must be a text of 1 to " + MAX_EXPLANATION + " characters");
        }
        JsonNode list = root.path("candidates");
        if (!list.isArray() || list.size() > MAX_CANDIDATES) {
            return none(INVALID, "candidates must be an array of at most " + MAX_CANDIDATES);
        }
        List<Candidate> candidates = new ArrayList<>();
        for (JsonNode c : list) {
            if (!c.isObject() || c.size() != 2 || !c.path("kind").isString() || !c.path("sql").isString()) {
                return none(INVALID, "a candidate must be {\"kind\", \"sql\"}");
            }
            String kind = c.path("kind").asString();
            String sql = c.path("sql").asString().strip();
            if (sql.isEmpty() || sql.length() > MAX_SQL) {
                return none(INVALID, "candidate sql must be 1 to " + MAX_SQL + " characters");
            }
            String refused = switch (kind) {
                case "CREATE_INDEX" -> indexProblem(sql, schema, table);
                case "QUERY_REWRITE" -> rewriteProblem(sql);
                default -> null;
            };
            if (!"CREATE_INDEX".equals(kind) && !"QUERY_REWRITE".equals(kind)) {
                return none(INVALID, "candidate kind must be CREATE_INDEX or QUERY_REWRITE, was " + kind);
            }
            if (refused != null) {
                return new AssistantAnswer(UNSAFE, refused, explanation.asString(), List.of());
            }
            candidates.add(new Candidate(kind, sql));
        }
        return new AssistantAnswer(USED, null, explanation.asString(), candidates);
    }

    private static String indexProblem(String sql, String schema, String table) {
        if (sql.contains(";")) {
            return "an index candidate must be a single statement";
        }
        Matcher m = CREATE_INDEX.matcher(sql);
        if (!m.find()) {
            return "an index candidate must be CREATE INDEX ... ON table (...)";
        }
        boolean otherSchema = m.group(1) != null && !m.group(1).equalsIgnoreCase(schema);
        if (otherSchema || !m.group(2).equalsIgnoreCase(table)) {
            return "an index candidate must be on the scanned table " + schema + "." + table;
        }
        return null;
    }

    private static String rewriteProblem(String sql) {
        if (sql.contains(";")) {
            return "a rewrite must be a single statement";
        }
        if (!SELECT.matcher(sql).find()) {
            return "a rewrite must be a SELECT";
        }
        // possessive quantifiers: the literal pattern must not recurse once per character (SonarQube java:S5998)
        Matcher writing = WRITING.matcher(sql.replaceAll("'(?:[^']++|'')*+'", "''"));
        if (writing.find()) {
            return "a rewrite must not contain " + writing.group().toUpperCase(Locale.ROOT);
        }
        return null;
    }
}
