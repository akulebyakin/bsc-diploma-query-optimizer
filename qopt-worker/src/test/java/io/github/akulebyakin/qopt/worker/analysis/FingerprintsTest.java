package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

import org.junit.jupiter.api.Test;

class FingerprintsTest {

    @Test
    void collapsesWhitespaceCaseAndInLists() {
        assertThat(StatementFingerprint.normalize("  SELECT a\n\tFROM t WHERE id IN (?, ?,?)  AND b = ? "))
                .isEqualTo("select a from t where id in (?) and b = ?");
        assertThat(StatementFingerprint.of("select a from t where id in (?)"))
                .isEqualTo(StatementFingerprint.of("SELECT a FROM t WHERE id IN ( ?, ?, ?, ? )"))
                .hasSize(64);
        assertThat(StatementFingerprint.of("select a from t where id = ?"))
                .isNotEqualTo(StatementFingerprint.of("select a from t where id in (?)"));
    }

    @Test
    void keepsCaseOfQuotedIdentifiers() {
        assertThat(StatementFingerprint.normalize("SELECT \"MixedCase\" FROM T")).isEqualTo("select \"MixedCase\" from t");
        assertThat(StatementFingerprint.of("select \"A\" from t")).isNotEqualTo(StatementFingerprint.of("select \"a\" from t"));
    }

    @Test
    void listsWithLiteralsOrSubqueriesAreNotCollapsed() {
        assertThat(StatementFingerprint.normalize("select 1 from t where id in (select id from u)"))
                .isEqualTo("select 1 from t where id in (select id from u)");
        assertThat(StatementFingerprint.normalize("select 1 from t where minin (?, ?)"))
                .isEqualTo("select 1 from t where minin (?, ?)");
    }

    @Test
    void placeholdersBecomePositionalParameters() {
        String sql = "select \"a?\" from owners o where o.last_name like ? escape ?";
        assertThat(Fingerprints.placeholders(sql)).isEqualTo(2);
        assertThat(Fingerprints.toPositional(sql))
                .isEqualTo("select \"a?\" from owners o where o.last_name like $1 escape E'\\\\'");
    }

    @Test
    void lexerSkipsCommentsStringsAndJdbcEscapes() {
        String sql = "select a ?? 'k' from t /* x = ? */ where b = ? -- c = ?\n and d = '?' and e = ?";
        assertThat(Fingerprints.placeholders(sql)).isEqualTo(2);
        assertThat(Fingerprints.toPositional(sql))
                .isEqualTo("select a ? 'k' from t /* x = ? */ where b = $1 -- c = ?\n and d = '?' and e = $2");
    }

    @Test
    void planningSqlUsesLiteralsForPrefixParametersAndEscapeAndRenumbersTheRest() {
        String sql = "select o.id from owners o where o.last_name like ? escape ? and o.city = ? limit ?";
        assertThat(Fingerprints.toPlanningSql(sql, java.util.Map.of(1, Fingerprints.PREFIX_LITERAL)))
                .isEqualTo("select o.id from owners o where o.last_name like 'a%' escape E'\\\\' and o.city = $1"
                        + " limit $2");
        assertThat(Fingerprints.toPlanningSql(sql, java.util.Map.of()))
                .isEqualTo("select o.id from owners o where o.last_name like $1 escape E'\\\\' and o.city = $2"
                        + " limit $3");
    }

    @Test
    void queriesAreRecognizedAfterCommentsAndParentheses() {
        assertThat(Fingerprints.isQuery("/* app */ -- x\n (SELECT 1)")).isTrue();
        assertThat(Fingerprints.isQuery("  with x as (select 1) select * from x")).isTrue();
        assertThat(Fingerprints.isQuery("delete from visits where id = ?")).isFalse();
        assertThat(Fingerprints.isQuery("/* select */ update t set a = ?")).isFalse();
    }

    @Test
    void doubledQuotesStayInsideStringsAndIdentifiers() {
        assertThat(Fingerprints.placeholders("select 'it''s ?' from t where a = ?")).isEqualTo(1);
        assertThat(Fingerprints.placeholders("select \"a\"\"?\" from t where a = ?")).isEqualTo(1);
        // a closing quote as the very last character, and an unterminated string that swallows the rest
        assertThat(Fingerprints.toPositional("select ? from t where a = 'x'"))
                .isEqualTo("select $1 from t where a = 'x'");
        assertThat(Fingerprints.toPositional("select ? from t where a = 'x ?")).isEqualTo(
                "select $1 from t where a = 'x ?");
        assertThat(Fingerprints.toPositional("select ? from t where a = 'x''")).isEqualTo(
                "select $1 from t where a = 'x''");
    }

    @Test
    void commentsRunToTheEndWhenNotClosed() {
        assertThat(Fingerprints.toPositional("select ? -- c = ?")).isEqualTo("select $1 -- c = ?");
        assertThat(Fingerprints.toPositional("select ? /* c = ?")).isEqualTo("select $1 /* c = ?");
        assertThat(Fingerprints.toPositional("select ? /* a */ , ?")).isEqualTo("select $1 /* a */ , $2");
        assertThat(Fingerprints.placeholders("select ?? ?")).isEqualTo(1);
        assertThat(Fingerprints.toPositional("select ?")).isEqualTo("select $1");
    }

    @Test
    void queryDetectionOnDegenerateInput() {
        assertThat(Fingerprints.isQuery("")).isFalse();
        assertThat(Fingerprints.isQuery("   ")).isFalse();
        assertThat(Fingerprints.isQuery("-- select")).isFalse();
        assertThat(Fingerprints.isQuery("/* select")).isFalse();
        assertThat(Fingerprints.isQuery("-- x\nselect 1")).isTrue();
        assertThat(Fingerprints.isQuery("/**/select 1")).isTrue();
        assertThat(Fingerprints.isQuery("((WITH x as (select 1) select 1))")).isTrue();
        assertThat(Fingerprints.isQuery("selection")).isTrue();
    }

    @Test
    void aBlockCommentCloseIsSearchedAfterItsOpening() {
        // "/*/" does not close the comment: the "*/" that closes it comes after the opening "/*"
        assertThat(Fingerprints.toPositional("select /*/ ? */ ?")).isEqualTo("select /*/ ? */ $1");
        assertThat(Fingerprints.isQuery("/*/ select */ update t set a = ?")).isFalse();
        // an unterminated comment after leading blanks ends the scan
        assertThat(Fingerprints.isQuery("  /* select")).isFalse();
        assertThat(Fingerprints.isQuery("  -- select")).isFalse();
    }

    @Test
    void collapsesAnInListWithFiftyThousandPlaceholdersWithoutStackOverflow() {
        // found by the SonarQube gate (rule S5998, step B15): the repeated group of the earlier pattern recursed once
        // per placeholder and threw StackOverflowError from about 1 000 of them; PostgreSQL allows 65535 parameters
        String sql = "select * from t where id in (?" + ", ?".repeat(49_999) + ")";
        assertThat(StatementFingerprint.normalize(sql)).isEqualTo("select * from t where id in (?)");
    }
}
