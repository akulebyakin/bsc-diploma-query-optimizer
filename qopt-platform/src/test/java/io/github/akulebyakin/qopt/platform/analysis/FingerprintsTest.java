package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FingerprintsTest {

    @Test
    void collapsesWhitespaceCaseAndInLists() {
        assertThat(Fingerprints.normalize("  SELECT a\n\tFROM t WHERE id IN (?, ?,?)  AND b = ? "))
                .isEqualTo("select a from t where id in (?) and b = ?");
        assertThat(Fingerprints.of("select a from t where id in (?)"))
                .isEqualTo(Fingerprints.of("SELECT a FROM t WHERE id IN ( ?, ?, ?, ? )"))
                .hasSize(64);
        assertThat(Fingerprints.of("select a from t where id = ?"))
                .isNotEqualTo(Fingerprints.of("select a from t where id in (?)"));
    }

    @Test
    void keepsCaseOfQuotedIdentifiers() {
        assertThat(Fingerprints.normalize("SELECT \"MixedCase\" FROM T")).isEqualTo("select \"MixedCase\" from t");
        assertThat(Fingerprints.of("select \"A\" from t")).isNotEqualTo(Fingerprints.of("select \"a\" from t"));
    }

    @Test
    void listsWithLiteralsOrSubqueriesAreNotCollapsed() {
        assertThat(Fingerprints.normalize("select 1 from t where id in (select id from u)"))
                .isEqualTo("select 1 from t where id in (select id from u)");
        assertThat(Fingerprints.normalize("select 1 from t where minin (?, ?)"))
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
}
