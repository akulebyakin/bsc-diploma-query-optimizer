package db.migration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The frozen fingerprint text of V7_1 (the equality with the platform's analysis is checked in qopt-platform). */
class V7_1FingerprintTextTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SELECT  *\n FROM Owners WHERE id = ?|select * from owners where id = ?",
            "  select 1  |select 1",
            "select \"Pet\".Name from \"Pet\"|select \"Pet\".name from \"Pet\"",
            "select * from v where pet_id IN (?, ?, ?)|select * from v where pet_id in (?)",
            "select * from v where pet_id in(?)|select * from v where pet_id in (?)",
            "select * from v where pet_id in ( ? ,? )|select * from v where pet_id in (?)"})
    void fingerprintTextCollapsesWhitespaceLowersOutsideQuotesAndShortensInLists(String sql, String expected) {
        assertThat(V7_1__normalize_workload_data.fingerprintText(sql)).isEqualTo(expected);
    }

    @Test
    void sha256IsLowerCaseHex() throws Exception {
        // test vector "abc" of FIPS 180-2
        assertThat(V7_1__normalize_workload_data.sha256("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
