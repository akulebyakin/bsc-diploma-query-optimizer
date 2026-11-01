package io.github.akulebyakin.qopt.collector;

/**
 * Replaces inline literals in SQL text with {@code ?} (US1.4, NFR4).
 *
 * <p>Handles what Hibernate and hand-written PostgreSQL SQL contain: single-quoted strings with doubled quotes,
 * {@code E'...'} strings with backslash escapes, prefixed strings ({@code B'..'}, {@code X'..'}, {@code N'..'},
 * {@code U&'..'}), dollar-quoted strings ({@code $$..$$}, {@code $tag$..$tag$}), numeric literals that are not part of
 * an identifier, and comments. Comments are removed because they may carry values. Double-quoted identifiers, JDBC
 * placeholders {@code ?} and positional parameters {@code $1} are kept. This is a lexer, not a parser: it does not
 * validate SQL and never throws for malformed input (an unterminated literal is replaced up to the end of the text).
 * Where the literal boundaries are ambiguous ({@code \'} inside a plain string), it fails closed and replaces
 * everything from the opening quote to the end of the statement.
 */
public final class SqlNormalizer {

    private SqlNormalizer() {
    }

    public static String normalize(String sql) {
        if (sql == null || sql.isEmpty()) {
            return sql;
        }
        int n = sql.length();
        StringBuilder out = new StringBuilder(n);
        int i = 0;
        while (i < n) {
            char c = sql.charAt(i);
            if (c == '\'') {
                i = skipQuoted(sql, i + 1, false);
                out.append('?');
            } else if ((c == 'E' || c == 'e') && next(sql, i) == '\'' && !identifierBefore(sql, i)) {
                i = skipQuoted(sql, i + 2, true);
                out.append('?');
            } else if ((c == 'B' || c == 'b' || c == 'X' || c == 'x' || c == 'N' || c == 'n')
                    && next(sql, i) == '\'' && !identifierBefore(sql, i)) {
                i = skipQuoted(sql, i + 2, false);
                out.append('?');
            } else if ((c == 'U' || c == 'u') && next(sql, i) == '&' && i + 2 < n && sql.charAt(i + 2) == '\''
                    && !identifierBefore(sql, i)) {
                i = skipQuoted(sql, i + 3, false);
                out.append('?');
            } else if (c == '"') {
                int end = skipIdentifier(sql, i + 1);
                out.append(sql, i, end);
                i = end;
            } else if (c == '-' && next(sql, i) == '-') {
                i = skipLineComment(sql, i + 2);
                out.append(' ');
            } else if (c == '/' && next(sql, i) == '*') {
                i = skipBlockComment(sql, i + 2);
                out.append(' ');
            } else if (c == '$') {
                int tagEnd = dollarTagEnd(sql, i);
                if (tagEnd > 0 && !identifierBefore(sql, i)) {
                    String tag = sql.substring(i, tagEnd + 1);
                    int close = sql.indexOf(tag, tagEnd + 1);
                    i = close < 0 ? n : close + tag.length();
                    out.append('?');
                } else {
                    out.append(c);
                    i++;
                }
            } else if (isDigit(c) || (c == '.' && isDigit(next(sql, i)))) {
                if (identifierBefore(sql, i) || (i > 0 && sql.charAt(i - 1) == '$')) {
                    out.append(c);
                    i++;
                } else {
                    i = skipNumber(sql, i);
                    out.append('?');
                }
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static char next(String s, int i) {
        return i + 1 < s.length() ? s.charAt(i + 1) : '\0';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    /** True if the character before {@code i} continues an identifier or number, e.g. {@code v1_0} or {@code t.e'}. */
    private static boolean identifierBefore(String s, int i) {
        return i > 0 && isIdentifierPart(s.charAt(i - 1));
    }

    /** Skips a quoted string body starting after the opening quote; returns the index after the closing quote. */
    private static int skipQuoted(String s, int i, boolean backslashEscapes) {
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (backslashEscapes && c == '\\') {
                i += 2;
            } else if (c == '\\' && next(s, i) == '\'') {
                // \' in a plain string: an escape under standard_conforming_strings=off or MySQL, a closing quote
                // otherwise. The quote structure is ambiguous, so the rest of the statement is masked (fail closed).
                return n;
            } else if (c == '\'') {
                if (next(s, i) == '\'') {
                    i += 2;
                } else {
                    return i + 1;
                }
            } else {
                i++;
            }
        }
        return n;
    }

    private static int skipIdentifier(String s, int i) {
        int n = s.length();
        while (i < n) {
            if (s.charAt(i) == '"') {
                if (next(s, i) == '"') {
                    i += 2;
                } else {
                    return i + 1;
                }
            } else {
                i++;
            }
        }
        return n;
    }

    private static int skipLineComment(String s, int i) {
        int end = s.indexOf('\n', i);
        return end < 0 ? s.length() : end;
    }

    /** PostgreSQL block comments nest. */
    private static int skipBlockComment(String s, int i) {
        int n = s.length();
        int depth = 1;
        while (i < n) {
            if (s.charAt(i) == '/' && next(s, i) == '*') {
                depth++;
                i += 2;
            } else if (s.charAt(i) == '*' && next(s, i) == '/') {
                depth--;
                i += 2;
                if (depth == 0) {
                    return i;
                }
            } else {
                i++;
            }
        }
        return n;
    }

    /**
     * Returns the index of the closing {@code $} of a dollar-quote tag starting at {@code i} ({@code $$} or
     * {@code $tag$}), or -1 if this is not a tag (for example the positional parameter {@code $1}).
     */
    private static int dollarTagEnd(String s, int i) {
        int n = s.length();
        int j = i + 1;
        if (j < n && s.charAt(j) == '$') {
            return j;
        }
        if (j >= n || !(Character.isLetter(s.charAt(j)) || s.charAt(j) == '_')) {
            return -1;
        }
        while (j < n && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_')) {
            j++;
        }
        return j < n && s.charAt(j) == '$' ? j : -1;
    }

    /** Skips digits, a decimal point, an exponent and hexadecimal or binary forms. */
    private static int skipNumber(String s, int i) {
        int n = s.length();
        if (s.charAt(i) == '0' && i + 1 < n && "xXbBoO".indexOf(s.charAt(i + 1)) >= 0) {
            i += 2;
            while (i < n && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_')) {
                i++;
            }
            return i;
        }
        while (i < n && (isDigit(s.charAt(i)) || s.charAt(i) == '.' || s.charAt(i) == '_')) {
            i++;
        }
        if (i < n && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < n && (s.charAt(j) == '+' || s.charAt(j) == '-')) {
                j++;
            }
            if (j < n && isDigit(s.charAt(j))) {
                i = j;
                while (i < n && isDigit(s.charAt(i))) {
                    i++;
                }
            }
        }
        return i;
    }
}
