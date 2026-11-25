package db.migration;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.platform.analysis.Fingerprints;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * V7_1 (in qopt-migrate) keeps a frozen copy of the fingerprint text so that the migration module does not depend on
 * the analysis code. As long as the analysis computes fingerprints the same way, both must agree; otherwise rows
 * migrated by V7_1 and rows stored by ingest would fall into different groups.
 */
class V7_1FingerprintTest {

    @Provide
    Arbitrary<String> statements() {
        Arbitrary<String> token = Arbitraries.of("select", "SELECT", "*", "from", "FROM", "\"Pet\"", "Owners", "where",
                "id", "=", "?", "in", "IN", "(?)", "(?, ?)", "( ? , ? , ? )", "(", ")", ",", "and", "'O''Brien'",
                "\"Name\"", "like", "escape", "--", "/*", "*/", "\n", "\t", "  ");
        return token.list().ofMinSize(1).ofMaxSize(25).map(parts -> String.join(" ", parts));
    }

    @Property(tries = 500, seed = "20261125")
    void frozenFingerprintTextEqualsTheAnalysis(@ForAll("statements") String sql) throws Exception {
        String frozen = V7_1__normalize_workload_data.fingerprintText(sql);
        assertThat(frozen).isEqualTo(Fingerprints.normalize(sql));
        assertThat(V7_1__normalize_workload_data.sha256(frozen)).isEqualTo(Fingerprints.of(sql));
    }
}
