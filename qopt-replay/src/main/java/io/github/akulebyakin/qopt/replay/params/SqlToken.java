package io.github.akulebyakin.qopt.replay.params;

import java.util.Locale;

/**
 * One lexical token of a normalized SQL statement.
 *
 * @param kind  token class
 * @param text  exact source text
 * @param start offset of the first character in the statement
 * @param end   offset after the last character
 */
record SqlToken(Kind kind, String text, int start, int end) {

    enum Kind { IDENTIFIER, QUOTED_IDENTIFIER, PLACEHOLDER, NUMBER, STRING, OPERATOR, PUNCTUATION }

    /** True for an unquoted identifier equal to the keyword, ignoring case. */
    boolean isKeyword(String keyword) {
        return kind == Kind.IDENTIFIER && text.equalsIgnoreCase(keyword);
    }

    boolean is(String symbol) {
        return (kind == Kind.OPERATOR || kind == Kind.PUNCTUATION) && text.equals(symbol);
    }

    boolean isName() {
        return kind == Kind.IDENTIFIER || kind == Kind.QUOTED_IDENTIFIER;
    }

    /** Identifier as PostgreSQL resolves it: unquoted names fold to lower case, quoted names are exact. */
    String name() {
        return switch (kind) {
            case IDENTIFIER -> text.toLowerCase(Locale.ROOT);
            case QUOTED_IDENTIFIER -> text.substring(1, text.length() - 1).replace("\"\"", "\"");
            default -> throw new IllegalStateException("not a name: " + text);
        };
    }
}
