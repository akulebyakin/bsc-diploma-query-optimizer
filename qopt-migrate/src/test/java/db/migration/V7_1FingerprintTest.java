package db.migration;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * V7_1 keeps a frozen copy of the fingerprint text (ADR 0028). As long as the services compute fingerprints the same
 * way ({@link StatementFingerprint}, used by qopt-ingest when it stores a statement and by the analysis of
 * qopt-worker), both must agree; otherwise rows migrated by V7_1 and rows stored by ingest would fall into different
 * groups. Moved here from qopt-platform in step B11.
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
    void frozenFingerprintTextEqualsTheSharedFingerprint(@ForAll("statements") String sql) throws Exception {
        String frozen = V7_1__normalize_workload_data.fingerprintText(sql);
        assertThat(frozen).isEqualTo(StatementFingerprint.normalize(sql));
        assertThat(V7_1__normalize_workload_data.sha256(frozen)).isEqualTo(StatementFingerprint.of(sql));
    }
}
