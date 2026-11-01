package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class JdbcAnalysisDatabaseTest {

    @Test
    void oneTrailingSemicolonIsRemovedAndStackedStatementsAreRefused() {
        assertThat(JdbcAnalysisDatabase.singleStatement(" select 1 ;\n")).isEqualTo("select 1 ");
        assertThatThrownBy(() -> JdbcAnalysisDatabase.singleStatement("select 1; drop table t"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JdbcAnalysisDatabase.singleStatement("select 1;;"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
