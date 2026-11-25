package db.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The frozen fingerprint text of V7_1 (the equality with the shared fingerprint is checked by V7_1FingerprintTest). */
class V7_1FingerprintTextTest {

    static Stream<Arguments> statements() {
        return Stream.of(
                Arguments.of("SELECT  *\n FROM Owners WHERE id = ?", "select * from owners where id = ?"),
                Arguments.of("  select 1  ", "select 1"),
                Arguments.of("select \"Pet\".Name from \"Pet\"", "select \"Pet\".name from \"Pet\""),
                Arguments.of("select * from v where pet_id IN (?, ?, ?)", "select * from v where pet_id in (?)"),
                Arguments.of("select * from v where pet_id in(?)", "select * from v where pet_id in (?)"),
                Arguments.of("select * from v where pet_id in ( ? ,? )", "select * from v where pet_id in (?)"));
    }

    @ParameterizedTest
    @MethodSource("statements")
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
