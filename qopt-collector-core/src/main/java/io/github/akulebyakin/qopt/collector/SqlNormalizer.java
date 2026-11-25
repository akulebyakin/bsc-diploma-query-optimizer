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
 *
 * <p>A backslash before a quote ({@code \'}) inside a plain string has two readings: with
 * {@code standard_conforming_strings=on} (PostgreSQL's default) the backslash is an ordinary character and the quote
 * closes the string; with it off (or in MySQL) the backslash escapes the quote. The text is therefore lexed in both
 * readings. When only the standard reading terminates every literal, the other one cannot be the SQL the database ran,
 * and the standard reading is used: Hibernate's {@code like ? escape '\' fetch first ? rows only} becomes
 * {@code like ? escape ? fetch first ? rows only}, so the placeholder after the escape literal keeps its own {@code ?}
 * and each JDBC parameter its own placeholder. In every other case (only the escaping reading is complete, both are,
 * or neither) the boundaries stay ambiguous and the normalizer fails closed: everything from the opening quote of the
 * first such string to the end of the statement is replaced by one {@code ?}.
 */
public final class SqlNormalizer {

    private SqlNormalizer() {
    }

    public static String normalize(String sql) {
        if (sql == null || sql.isEmpty()) {
            return sql;
        }
        Lexed standard = lex(sql, Reading.STANDARD);
        if (!standard.backslashQuote()) {
            return standard.text();
        }
        if (standard.complete() && !lex(sql, Reading.BACKSLASH_ESCAPES).complete()) {
            return standard.text();
        }
        return lex(sql, Reading.FAIL_CLOSED).text();
    }

    /** How a backslash before a quote inside a plain (not {@code E''}) string is read. */
    private enum Reading {
        /** {@code standard_conforming_strings=on}: the backslash is an ordinary character. */
        STANDARD,
        /** {@code standard_conforming_strings=off} or MySQL: the backslash escapes the next character. */
        BACKSLASH_ESCAPES,
        /** Ambiguous: the string and the rest of the statement are replaced. */
        FAIL_CLOSED
    }

    /**
     * Result of one pass.
     *
     * @param text           the normalized text
     * @param complete       every literal and comment was terminated before the end of the text
     * @param backslashQuote a plain string contained {@code \'}
     */
    private record Lexed(String text, boolean complete, boolean backslashQuote) {
    }

    /** Scanner state of one pass: the position and what was seen. */
    private static final class Scan {
        final String sql;
        final Reading reading;
        int i;
        boolean complete = true;
        boolean backslashQuote;

        Scan(String sql, Reading reading) {
            this.sql = sql;
            this.reading = reading;
        }
    }

    private static Lexed lex(String sql, Reading reading) {
        int n = sql.length();
        StringBuilder out = new StringBuilder(n);
        Scan scan = new Scan(sql, reading);
        while (scan.i < n) {
            int i = scan.i;
            char c = sql.charAt(i);
            if (c == '\'') {
                skipQuoted(scan, i + 1, false);
                out.append('?');
            } else if ((c == 'E' || c == 'e') && next(sql, i) == '\'' && !identifierBefore(sql, i)) {
                skipQuoted(scan, i + 2, true);
                out.append('?');
            } else if ((c == 'B' || c == 'b' || c == 'X' || c == 'x' || c == 'N' || c == 'n')
                    && next(sql, i) == '\'' && !identifierBefore(sql, i)) {
                skipQuoted(scan, i + 2, false);
                out.append('?');
            } else if ((c == 'U' || c == 'u') && next(sql, i) == '&' && i + 2 < n && sql.charAt(i + 2) == '\''
                    && !identifierBefore(sql, i)) {
                skipQuoted(scan, i + 3, false);
                out.append('?');
            } else if (c == '"') {
                int end = skipIdentifier(sql, i + 1);
                out.append(sql, i, end);
                scan.i = end;
            } else if (c == '-' && next(sql, i) == '-') {
                scan.i = skipLineComment(sql, i + 2);
                out.append(' ');
            } else if (c == '/' && next(sql, i) == '*') {
                scan.i = skipBlockComment(scan, i + 2);
                out.append(' ');
            } else if (c == '$') {
                int tagEnd = dollarTagEnd(sql, i);
                if (tagEnd > 0 && !identifierBefore(sql, i)) {
                    String tag = sql.substring(i, tagEnd + 1);
                    int close = sql.indexOf(tag, tagEnd + 1);
                    if (close < 0) {
                        scan.complete = false;
                    }
                    scan.i = close < 0 ? n : close + tag.length();
                    out.append('?');
                } else {
                    out.append(c);
                    scan.i++;
                }
            } else if (isDigit(c) || (c == '.' && isDigit(next(sql, i)))) {
                if (identifierBefore(sql, i) || (i > 0 && sql.charAt(i - 1) == '$')) {
                    out.append(c);
                    scan.i++;
                } else {
                    scan.i = skipNumber(sql, i);
                    out.append('?');
                }
            } else {
                out.append(c);
                scan.i++;
            }
        }
        return new Lexed(out.toString(), scan.complete, scan.backslashQuote);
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

    /**
     * Skips a quoted string body starting after the opening quote and sets the position after the closing quote
     * ({@code escapes}: an {@code E''} string, where a backslash always escapes the next character).
     */
    private static void skipQuoted(Scan scan, int start, boolean escapes) {
        String s = scan.sql;
        int n = s.length();
        int i = start;
        while (i < n) {
            char c = s.charAt(i);
            if (c == '\\' && !escapes && next(s, i) == '\'') {
                scan.backslashQuote = true;
                if (scan.reading == Reading.FAIL_CLOSED) {
                    // the quote structure is ambiguous (see the class comment): mask the rest of the statement
                    scan.i = n;
                    return;
                }
            }
            if (c == '\\' && (escapes || scan.reading == Reading.BACKSLASH_ESCAPES)) {
                i += 2;
            } else if (c == '\'') {
                if (next(s, i) == '\'') {
                    i += 2;
                } else {
                    scan.i = i + 1;
                    return;
                }
            } else {
                i++;
            }
        }
        scan.complete = false;
        scan.i = n;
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
    private static int skipBlockComment(Scan scan, int start) {
        String s = scan.sql;
        int n = s.length();
        int depth = 1;
        int i = start;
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
        scan.complete = false;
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
