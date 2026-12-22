package io.github.akulebyakin.qopt.commons.workload;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StatementFingerprintTest {

    @Test
    void collapsesWhitespaceAndLowerCasesOutsideQuotedIdentifiers() {
        assertThat(StatementFingerprint.normalize("  SELECT *\n\tFROM \"Pet\"   WHERE Id = ?  "))
                .isEqualTo("select * from \"Pet\" where id = ?");
    }

    @Test
    void writesEveryInListAsOnePlaceholder() {
        assertThat(StatementFingerprint.normalize("select * from t where a IN (?, ?, ?) and b in(?)"))
                .isEqualTo("select * from t where a in (?) and b in (?)");
        assertThat(StatementFingerprint.of("select * from t where a in (?, ?)"))
                .isEqualTo(StatementFingerprint.of("SELECT * FROM t WHERE a IN ( ? )"));
    }

    @Test
    void rowCountsAndTheConstantOfExistsDoNotSplitAGroup() {
        // ADR 0071: a text stored by an older collector (all literals masked) stays in the same group
        assertThat(StatementFingerprint.of("select id from t limit 20 offset 40"))
                .isEqualTo(StatementFingerprint.of("select id from t LIMIT ? OFFSET ?"));
        assertThat(StatementFingerprint.normalize("select id from t offset 5 rows fetch first 10 rows only"))
                .isEqualTo("select id from t offset ? rows fetch first ? rows only");
        assertThat(StatementFingerprint.of("select id from t where exists(select 1 from u)"))
                .isEqualTo(StatementFingerprint.of("select id from t where exists(select ? from u)"));
    }

    @Test
    void fingerprintIsSha256HexOfTheText() {
        // SHA-256("abc"), FIPS 180-2 test vector
        assertThat(StatementFingerprint.sha256("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(StatementFingerprint.of("ABC")).isEqualTo(StatementFingerprint.sha256("abc"));
        assertThat(StatementFingerprint.of("select 1")).hasSize(64).matches("[0-9a-f]+");
    }

    @Test
    void collapsesAnInListWithFiftyThousandPlaceholdersWithoutStackOverflow() {
        // found by the SonarQube gate (rule S5998, step B15): the repeated group of the earlier pattern recursed once
        // per placeholder and threw StackOverflowError from about 1 000 of them; PostgreSQL allows 65535 parameters
        String sql = "select * from t where id in (?" + ", ?".repeat(49_999) + ")";
        assertThat(StatementFingerprint.normalize(sql)).isEqualTo("select * from t where id in (?)");
    }
}
