package io.github.akulebyakin.qopt.ingest.batch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StatementFingerprintsTest {

    @Test
    void collapsesWhitespaceAndLowerCasesOutsideQuotedIdentifiers() {
        assertThat(StatementFingerprints.normalize("  SELECT *\n\tFROM \"Pet\"   WHERE Id = ?  "))
                .isEqualTo("select * from \"Pet\" where id = ?");
    }

    @Test
    void writesEveryInListAsOnePlaceholder() {
        assertThat(StatementFingerprints.normalize("select * from t where a IN (?, ?, ?) and b in(?)"))
                .isEqualTo("select * from t where a in (?) and b in (?)");
        assertThat(StatementFingerprints.of("select * from t where a in (?, ?)"))
                .isEqualTo(StatementFingerprints.of("SELECT * FROM t WHERE a IN ( ? )"));
    }

    @Test
    void fingerprintIsSha256HexOfTheText() {
        // SHA-256("abc"), FIPS 180-2 test vector
        assertThat(StatementFingerprints.sha256("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(StatementFingerprints.of("ABC")).isEqualTo(StatementFingerprints.sha256("abc"));
        assertThat(StatementFingerprints.of("select 1")).hasSize(64).matches("[0-9a-f]+");
    }

    @Test
    void collapsesAnInListWithFiftyThousandPlaceholdersWithoutStackOverflow() {
        // found by the SonarQube gate (rule S5998, step B15): the repeated group of the earlier pattern recursed once
        // per placeholder and threw StackOverflowError from about 1 000 of them; PostgreSQL allows 65535 parameters
        String sql = "select * from t where id in (?" + ", ?".repeat(49_999) + ")";
        assertThat(StatementFingerprints.normalize(sql)).isEqualTo("select * from t where id in (?)");
    }
}
