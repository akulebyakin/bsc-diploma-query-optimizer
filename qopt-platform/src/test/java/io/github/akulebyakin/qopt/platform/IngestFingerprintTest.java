package io.github.akulebyakin.qopt.platform;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.ingest.batch.StatementFingerprints;
import io.github.akulebyakin.qopt.platform.analysis.Fingerprints;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * qopt-ingest computes the fingerprint when it stores a statement, with a copy of the analysis function, so that the
 * ingest service does not depend on the analysis code (step B4). Both must agree; otherwise statements stored by
 * ingest and statements grouped by the analysis would fall into different groups. When step B5 moves the analysis to
 * qopt-worker, this test moves with {@code Fingerprints}.
 */
class IngestFingerprintTest {

    @Provide
    Arbitrary<String> statements() {
        Arbitrary<String> token = Arbitraries.of("select", "SELECT", "*", "from", "FROM", "\"Pet\"", "Owners", "where",
                "id", "=", "?", "in", "IN", "(?)", "(?, ?)", "( ? , ? , ? )", "(", ")", ",", "and", "'O''Brien'",
                "\"Name\"", "like", "escape", "--", "/*", "*/", "\n", "\t", "  ");
        return token.list().ofMinSize(1).ofMaxSize(25).map(parts -> String.join(" ", parts));
    }

    @Property(tries = 500, seed = "20261125")
    void ingestFingerprintEqualsTheAnalysis(@ForAll("statements") String sql) {
        assertThat(StatementFingerprints.normalize(sql)).isEqualTo(Fingerprints.normalize(sql));
        assertThat(StatementFingerprints.of(sql)).isEqualTo(Fingerprints.of(sql));
    }
}
