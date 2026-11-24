package io.github.akulebyakin.qopt.replay.params;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.akulebyakin.qopt.replay.params.SqlToken.Kind;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Token kinds, texts and offsets of {@link SqlLexer}; the offsets are counted by hand in each comment. */
class SqlLexerTest {

    private static SqlToken t(Kind kind, String text, int start) {
        return new SqlToken(kind, text, start, start + text.length());
    }

    @Test
    void simplePredicateWithOffsets() {
        // 0         1         2
        // 0123456789012345678901234
        // select a1 from t where x_$=?
        assertThat(SqlLexer.tokenize("select a1 from t where x_$=?")).containsExactly(
                t(Kind.IDENTIFIER, "select", 0), t(Kind.IDENTIFIER, "a1", 7), t(Kind.IDENTIFIER, "from", 10),
                t(Kind.IDENTIFIER, "t", 15), t(Kind.IDENTIFIER, "where", 17), t(Kind.IDENTIFIER, "x_$", 23),
                t(Kind.OPERATOR, "=", 26), t(Kind.PLACEHOLDER, "?", 27));
    }

    @Test
    void everyOperatorIsOneTokenAndLongestMatchWins() {
        List<SqlToken> tokens = SqlLexer.tokenize("<= >= <> != :: || = < >");
        assertThat(tokens).extracting(SqlToken::text).containsExactly("<=", ">=", "<>", "!=", "::", "||", "=", "<", ">");
        assertThat(tokens).allSatisfy(token -> assertThat(token.kind()).isEqualTo(Kind.OPERATOR));
        assertThat(tokens.get(1).start()).isEqualTo(3);
        assertThat(tokens.get(8).end()).isEqualTo(23);
    }

    @Test
    void otherSymbolsArePunctuationIncludingALoneDashOrSlash() {
        assertThat(SqlLexer.tokenize("(a.b, c) - d / e;")).extracting(SqlToken::kind, SqlToken::text).containsExactly(
                org.assertj.core.groups.Tuple.tuple(Kind.PUNCTUATION, "("),
                org.assertj.core.groups.Tuple.tuple(Kind.IDENTIFIER, "a"),
                org.assertj.core.groups.Tuple.tuple(Kind.PUNCTUATION, "."),
                org.assertj.core.groups.Tuple.tuple(Kind.IDENTIFIER, "b"),
                org.assertj.core.groups.Tuple.tuple(Kind.PUNCTUATION, ","),
                org.assertj.core.groups.Tuple.tuple(Kind.IDENTIFIER, "c"),
                org.assertj.core.groups.Tuple.tuple(Kind.PUNCTUATION, ")"),
                org.assertj.core.groups.Tuple.tuple(Kind.PUNCTUATION, "-"),
                org.assertj.core.groups.Tuple.tuple(Kind.IDENTIFIER, "d"),
                org.assertj.core.groups.Tuple.tuple(Kind.PUNCTUATION, "/"),
                org.assertj.core.groups.Tuple.tuple(Kind.IDENTIFIER, "e"),
                org.assertj.core.groups.Tuple.tuple(Kind.PUNCTUATION, ";"));
        // a dash or slash as the last character cannot start a comment
        assertThat(SqlLexer.tokenize("a -")).containsExactly(t(Kind.IDENTIFIER, "a", 0), t(Kind.PUNCTUATION, "-", 2));
        assertThat(SqlLexer.tokenize("a /")).containsExactly(t(Kind.IDENTIFIER, "a", 0), t(Kind.PUNCTUATION, "/", 2));
    }

    @Test
    void commentsAreSkippedUpToTheirEnd() {
        // 0123456789012345678901234
        // a -- ? x\nb /* ? */ c
        assertThat(SqlLexer.tokenize("a -- ? x\nb /* ? */ c")).containsExactly(
                t(Kind.IDENTIFIER, "a", 0), t(Kind.IDENTIFIER, "b", 9), t(Kind.IDENTIFIER, "c", 19));
        // a line comment at the very end, and an unterminated block comment, swallow the rest
        assertThat(SqlLexer.tokenize("a --?")).containsExactly(t(Kind.IDENTIFIER, "a", 0));
        assertThat(SqlLexer.tokenize("a /* ? b")).containsExactly(t(Kind.IDENTIFIER, "a", 0));
        // "/*/" is not a closed comment: the closing "*/" is searched after the opening one
        assertThat(SqlLexer.tokenize("a /*/ ? */ b")).containsExactly(
                t(Kind.IDENTIFIER, "a", 0), t(Kind.IDENTIFIER, "b", 11));
    }

    @Test
    void quotedIdentifiersAndStringsKeepDoubledQuotesInside() {
        // 0123456789012345678
        // "a""b" 'it''s' ?
        assertThat(SqlLexer.tokenize("\"a\"\"b\" 'it''s' ?")).containsExactly(
                t(Kind.QUOTED_IDENTIFIER, "\"a\"\"b\"", 0), t(Kind.STRING, "'it''s'", 7),
                t(Kind.PLACEHOLDER, "?", 15));
        // a quote doubled at the very end of an unterminated token stays inside it
        assertThat(SqlLexer.tokenize("'a''")).containsExactly(t(Kind.STRING, "'a''", 0));
        assertThat(SqlLexer.tokenize("\"a\"\"")).containsExactly(t(Kind.QUOTED_IDENTIFIER, "\"a\"\"", 0));
    }

    @Test
    void unterminatedQuotesRunToTheEnd() {
        assertThat(SqlLexer.tokenize("x = 'abc")).containsExactly(
                t(Kind.IDENTIFIER, "x", 0), t(Kind.OPERATOR, "=", 2), t(Kind.STRING, "'abc", 4));
        assertThat(SqlLexer.tokenize("x = \"abc")).containsExactly(
                t(Kind.IDENTIFIER, "x", 0), t(Kind.OPERATOR, "=", 2), t(Kind.QUOTED_IDENTIFIER, "\"abc", 4));
        assertThat(SqlLexer.tokenize("'")).containsExactly(t(Kind.STRING, "'", 0));
    }

    @Test
    void numbersIncludeDecimalsAndExponentLetters() {
        assertThat(SqlLexer.tokenize("1 2.50 3e5 x9")).containsExactly(
                t(Kind.NUMBER, "1", 0), t(Kind.NUMBER, "2.50", 2), t(Kind.NUMBER, "3e5", 7),
                t(Kind.IDENTIFIER, "x9", 11));
    }

    @Test
    void identifiersStartWithALetterOrUnderscore() {
        assertThat(SqlLexer.tokenize("_a $1 é")).containsExactly(
                t(Kind.IDENTIFIER, "_a", 0), t(Kind.PUNCTUATION, "$", 3), t(Kind.NUMBER, "1", 4),
                t(Kind.IDENTIFIER, "é", 6));
    }

    @Test
    void emptyAndBlankInputGiveNoTokens() {
        assertThat(SqlLexer.tokenize("")).isEmpty();
        assertThat(SqlLexer.tokenize(" \n\t ")).isEmpty();
    }

    @Test
    void tokenPredicatesAndNames() {
        SqlToken where = t(Kind.IDENTIFIER, "WHERE", 0);
        SqlToken quotedWhere = t(Kind.QUOTED_IDENTIFIER, "\"where\"", 0);
        assertThat(where.isKeyword("where")).isTrue();
        assertThat(quotedWhere.isKeyword("where")).isFalse();
        assertThat(where.name()).isEqualTo("where");
        assertThat(t(Kind.QUOTED_IDENTIFIER, "\"Mixed\"\"Case\"", 0).name()).isEqualTo("Mixed\"Case");
        assertThat(where.isName()).isTrue();
        assertThat(quotedWhere.isName()).isTrue();
        assertThat(t(Kind.STRING, "'x'", 0).isName()).isFalse();

        assertThat(t(Kind.OPERATOR, "=", 0).is("=")).isTrue();
        assertThat(t(Kind.PUNCTUATION, "(", 0).is("(")).isTrue();
        // only operators and punctuation are symbols: a string or identifier with the same text is not
        assertThat(t(Kind.STRING, "(", 0).is("(")).isFalse();
        assertThat(t(Kind.IDENTIFIER, "x", 0).is("x")).isFalse();
        assertThatThrownBy(() -> t(Kind.NUMBER, "1", 0).name()).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not a name: 1");
    }

    @Test
    void closingQuoteAsTheLastCharacter() {
        assertThat(SqlLexer.tokenize("x \"a\"")).containsExactly(
                t(Kind.IDENTIFIER, "x", 0), t(Kind.QUOTED_IDENTIFIER, "\"a\"", 2));
        assertThat(SqlLexer.tokenize("x 'a'")).containsExactly(t(Kind.IDENTIFIER, "x", 0), t(Kind.STRING, "'a'", 2));
    }
}
