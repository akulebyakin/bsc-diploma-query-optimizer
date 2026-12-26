package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.TreeMap;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.worker.analysis.checks.CheckProperties;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.mock.env.MockEnvironment;

/** The cards of the catalogue (ADR 0084) name the thresholds the checks really use by default. */
class ProblemTypeCardsTest {

    private static final AnalysisProperties ANALYSIS = Binder.get(new MockEnvironment())
            .bindOrCreate("qopt.analysis", AnalysisProperties.class);
    private static final CheckProperties CHECKS = CheckProperties.defaults();

    @Test
    void foundWhenNamesTheDefaultThreshold() throws IOException {
        Map<ProblemType, String> foundWhen = new TreeMap<>();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("qopt/problem-types.json")) {
            for (JsonNode card : JsonMapper.builder().build().readTree(in)) {
                foundWhen.put(ProblemType.valueOf(card.get("type").asString()), card.get("foundWhen").asString());
            }
        }
        String repeats = " " + ANALYSIS.nPlusOneThreshold() + " or more times";
        assertThat(foundWhen.get(ProblemType.N_PLUS_ONE)).contains(repeats);
        assertThat(foundWhen.get(ProblemType.WRITE_ONE_BY_ONE)).contains(repeats);
        assertThat(foundWhen.get(ProblemType.SEQUENCE_PER_ROW)).contains(repeats);
        String large = "more than %,d rows".formatted(ANALYSIS.fullScanRowThreshold());
        assertThat(foundWhen.get(ProblemType.FULL_SCAN)).contains(large);
        assertThat(foundWhen.get(ProblemType.PAGE_COUNT_SCAN)).contains(large);
        assertThat(foundWhen.get(ProblemType.CHATTY_REQUEST)).contains(CHECKS.chattyThreshold() + " or more");
        assertThat(foundWhen.get(ProblemType.UNBOUNDED_RESULT))
                .contains("%,d or more rows".formatted(CHECKS.largeResultRows()));
    }
}
