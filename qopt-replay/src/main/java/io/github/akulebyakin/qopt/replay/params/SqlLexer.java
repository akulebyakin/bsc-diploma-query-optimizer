package io.github.akulebyakin.qopt.replay.params;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a normalized statement into tokens. Like the collector's normalizer this is a lexer, not a parser; it knows
 * just enough PostgreSQL syntax to find placeholders and the names around them. Comments are skipped.
 */
final class SqlLexer {

    private static final String[] OPERATORS = {"<=", ">=", "<>", "!=", "::", "||", "=", "<", ">"};

    private SqlLexer() {
    }

    static List<SqlToken> tokenize(String sql) {
        List<SqlToken> tokens = new ArrayList<>();
        int i = 0;
        int n = sql.length();
        while (i < n) {
            char c = sql.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '-' && i + 1 < n && sql.charAt(i + 1) == '-') {
                while (i < n && sql.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && i + 1 < n && sql.charAt(i + 1) == '*') {
                int end = sql.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
            } else if (c == '?') {
                tokens.add(new SqlToken(SqlToken.Kind.PLACEHOLDER, "?", i, i + 1));
                i++;
            } else if (c == '"') {
                int j = i + 1;
                while (j < n) {
                    if (sql.charAt(j) == '"') {
                        if (j + 1 < n && sql.charAt(j + 1) == '"') {
                            j += 2;
                            continue;
                        }
                        break;
                    }
                    j++;
                }
                int end = Math.min(j + 1, n);
                tokens.add(new SqlToken(SqlToken.Kind.QUOTED_IDENTIFIER, sql.substring(i, end), i, end));
                i = end;
            } else if (c == '\'') {
                int j = i + 1;
                while (j < n) {
                    if (sql.charAt(j) == '\'') {
                        if (j + 1 < n && sql.charAt(j + 1) == '\'') {
                            j += 2;
                            continue;
                        }
                        break;
                    }
                    j++;
                }
                int end = Math.min(j + 1, n);
                tokens.add(new SqlToken(SqlToken.Kind.STRING, sql.substring(i, end), i, end));
                i = end;
            } else if (Character.isLetter(c) || c == '_') {
                int j = i + 1;
                while (j < n && (Character.isLetterOrDigit(sql.charAt(j)) || sql.charAt(j) == '_' || sql.charAt(j) == '$')) {
                    j++;
                }
                tokens.add(new SqlToken(SqlToken.Kind.IDENTIFIER, sql.substring(i, j), i, j));
                i = j;
            } else if (Character.isDigit(c)) {
                int j = i + 1;
                while (j < n && (Character.isLetterOrDigit(sql.charAt(j)) || sql.charAt(j) == '.')) {
                    j++;
                }
                tokens.add(new SqlToken(SqlToken.Kind.NUMBER, sql.substring(i, j), i, j));
                i = j;
            } else {
                String op = operatorAt(sql, i);
                if (op != null) {
                    tokens.add(new SqlToken(SqlToken.Kind.OPERATOR, op, i, i + op.length()));
                    i += op.length();
                } else {
                    tokens.add(new SqlToken(SqlToken.Kind.PUNCTUATION, String.valueOf(c), i, i + 1));
                    i++;
                }
            }
        }
        return tokens;
    }

    private static String operatorAt(String sql, int i) {
        for (String op : OPERATORS) {
            if (sql.startsWith(op, i)) {
                return op;
            }
        }
        return null;
    }
}
