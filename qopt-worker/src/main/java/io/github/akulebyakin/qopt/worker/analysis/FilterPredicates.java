package io.github.akulebyakin.qopt.worker.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the simple predicates of a scan's {@code Filter} as PostgreSQL prints it, e.g.
 * {@code ((visit_date >= $1) AND (description = $2))} or {@code (last_name ~~ like_escape($1, $2))}. Only
 * {@code column op value} terms joined by {@code AND} at the top level are understood; a term with {@code OR}, one
 * that compares two columns and one with another operator are left out.
 */
public final class FilterPredicates {

    public enum Kind { EQUALITY, RANGE, LIKE }

    /**
     * One term; {@code paramIndex} is the {@code $n} of the compared value, or 0 for a constant, whose text (without
     * a cast, quotes removed) is then in {@code constant}. {@code castType} is the type the filter converts the
     * column to ({@code (status)::text = $1}), null when the column is compared as it is.
     */
    public record Predicate(String column, Kind kind, int paramIndex, String constant, String castType) {

        public Predicate(String column, Kind kind, int paramIndex, String constant) {
            this(column, kind, paramIndex, constant, null);
        }

        public Predicate(String column, Kind kind, int paramIndex) {
            this(column, kind, paramIndex, null);
        }

        /** A LIKE pattern constant with a trailing and no leading wildcard, e.g. {@code 'a%'}. */
        boolean prefixPatternConstant() {
            return kind == Kind.LIKE && constant != null && constant.endsWith("%") && !constant.startsWith("%")
                    && !constant.startsWith("_");
        }
    }

    // (alias.)column, optionally wrapped as (column)::type, then an operator and the compared value
    private static final Pattern TERM = Pattern.compile(
            "^\\(?(?:(\\w+)\\.)?(\\w+|\"(?:[^\"]|\"\")++\")\\)?"
            + "(?:::([a-z][a-z0-9_ ]*(?:\\(\\d+(?:,\\d+)?\\))?(?:\\[\\])?))?\\s+(=|<=|>=|<|>|~~)\\s+(.+)$");
    // both sides of a join condition: (alias.)column, optionally converted
    private static final String COLUMN = "\\(?(\\w+|\"(?:[^\"]|\"\")++\")\\.(\\w+|\"(?:[^\"]|\"\")++\")\\)?"
            + "(?:::([a-z][a-z0-9_ ]*(?:\\(\\d+(?:,\\d+)?\\))?))?";
    private static final Pattern EQUAL_COLUMNS = Pattern.compile("^" + COLUMN + "\\s+=\\s+" + COLUMN + "$");
    private static final Pattern PARAM = Pattern.compile("\\$(\\d+)");
    private static final Pattern CONSTANT = Pattern.compile(
            "^(?:'((?:[^']|'')*+)'|(-?\\d+(?:\\.\\d+)?))(?:::[a-z][a-z0-9_ ]*)?$");

    private FilterPredicates() {
    }

    /** Predicates of the filter; empty if the filter is null or has no supported term. */
    public static List<Predicate> parse(String filter, String alias) {
        if (filter == null) {
            return List.of();
        }
        List<Predicate> predicates = new ArrayList<>();
        for (String term : conjuncts(stripParens(filter.strip()))) {
            Matcher m = TERM.matcher(stripParens(term));
            if (!m.matches() || (m.group(1) != null && !m.group(1).equals(alias))) {
                continue;
            }
            String value = m.group(5).strip();
            Matcher param = PARAM.matcher(value);
            Matcher constant = CONSTANT.matcher(value);
            int paramIndex;
            String constantText = null;
            if (param.find()) {
                paramIndex = Integer.parseInt(param.group(1));
            } else if (constant.matches()) {
                paramIndex = 0;
                constantText = constant.group(1) != null ? constant.group(1).replace("''", "'") : constant.group(2);
            } else {
                continue; // compares with another column or expression
            }
            Kind kind = switch (m.group(4)) {
                case "=" -> Kind.EQUALITY;
                case "~~" -> Kind.LIKE;
                default -> Kind.RANGE;
            };
            predicates.add(new Predicate(unquote(m.group(2)), kind, paramIndex, constantText,
                    m.group(3)));
        }
        return predicates;
    }

    /**
     * Columns of {@code alias} that the condition compares for equality with a column of another table, e.g. of
     * {@code (v.pet_id = p.id)}; empty if the condition is null.
     */
    static List<Predicate> joinColumns(String condition, String alias) {
        if (condition == null || alias == null) {
            return List.of();
        }
        List<Predicate> columns = new ArrayList<>();
        for (String term : conjuncts(stripParens(condition.strip()))) {
            Matcher m = EQUAL_COLUMNS.matcher(stripParens(term));
            if (!m.matches()) {
                continue;
            }
            boolean left = unquote(m.group(1)).equals(alias);
            if (left != unquote(m.group(4)).equals(alias)) { // exactly one side is this table
                columns.add(new Predicate(unquote(m.group(left ? 2 : 5)), Kind.EQUALITY, 0, null,
                        m.group(left ? 3 : 6)));
            }
        }
        return columns;
    }

    /** Whether a part of the filter was left out by {@link #parse} because of an {@code OR}. */
    static boolean hasAlternatives(String filter) {
        String expression = filter == null ? "" : stripParens(filter.strip());
        return conjuncts(expression).size() < split(expression, " AND ").size();
    }

    /** The terms joined by top-level {@code AND}; one with an {@code OR}, nested or not, is left out. */
    static List<String> conjuncts(String expression) {
        if (split(expression, " OR ").size() > 1) {
            return List.of();
        }
        return split(expression, " AND ").stream().filter(term -> !containsOr(term)).toList();
    }

    private static boolean containsOr(String term) {
        boolean quoted = false;
        for (int i = 0; i < term.length(); i++) {
            if (term.charAt(i) == '\'') {
                quoted = !quoted;
            } else if (!quoted && term.startsWith(" OR ", i)) {
                return true;
            }
        }
        return false;
    }

    /** Splits on {@code operator} outside parentheses and quotes. */
    private static List<String> split(String expression, String operator) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        boolean quoted = false;
        for (int i = 0; i < expression.length(); i++) {
            char c = expression.charAt(i);
            if (c == '\'') {
                quoted = !quoted;
            } else if (quoted) {
                continue;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            } else if (depth == 0 && expression.startsWith(operator, i)) {
                parts.add(expression.substring(start, i));
                start = i + operator.length();
            }
        }
        parts.add(expression.substring(start));
        return parts;
    }

    /** Removes parentheses that enclose the whole expression. */
    static String stripParens(String s) {
        String result = s.strip();
        while (result.startsWith("(") && result.endsWith(")") && enclosesAll(result)) {
            result = result.substring(1, result.length() - 1).strip();
        }
        return result;
    }

    private static boolean enclosesAll(String s) {
        int depth = 0;
        boolean quoted = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\'') {
                quoted = !quoted;
            } else if (!quoted && c == '(') {
                depth++;
            } else if (!quoted && c == ')') {
                depth--;
                if (depth == 0 && i < s.length() - 1) {
                    return false;
                }
            }
        }
        return true;
    }

    private static String unquote(String identifier) {
        return identifier.startsWith("\"") ? identifier.substring(1, identifier.length() - 1).replace("\"\"", "\"")
                : identifier;
    }
}
