package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Column;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Table;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Decisions the catalog records make for the advisors: byte-ordered collations, analysed tables, known locations. */
class AnalysisDatabaseRecordsTest {

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "b, C.UTF-8, true",
            "b, NULL, true",
            "c, C, true",
            "c, POSIX, true",
            "c, C.UTF-8, false",
            "c, en_US.utf8, false",
            "i, C, false",
            "i, POSIX, false",
            "NULL, C, false"})
    void byteOrderedCollations(String provider, String locale, boolean cLike) {
        assertThat(new Column("x", "text", provider, locale).cLikeCollation()).isEqualTo(cLike);
    }

    @ParameterizedTest
    @CsvSource({"-1, false", "-0.5, false", "0, true", "1, true", "1e9, true"})
    void tableIsAnalysedWhenReltuplesIsNotNegative(double reltuples, boolean analysed) {
        Table t = new Table(1, "public", "owners", reltuples);
        assertThat(t.analyzed()).isEqualTo(analysed);
        assertThat(t.qualifiedName()).isEqualTo("public.owners");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"a.B, m, 1, true", "a.B, NULL, NULL, true", "NULL, m, 1, false"})
    void locationIsKnownWhenTheClassIsKnown(String className, String method, Integer line, boolean known) {
        assertThat(new StatementRow.Location(className, method, line).known()).isEqualTo(known);
        assertThat(StatementRow.Location.UNKNOWN.known()).isFalse();
    }
}
