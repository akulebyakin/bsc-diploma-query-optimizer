package io.github.akulebyakin.qopt.api.suggestion.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

import org.junit.jupiter.api.Test;

class SuggestionSearchImplTest {

    @Test
    void withoutFiltersOnlyTheProject() {
        Map<String, Object> parameters = new LinkedHashMap<>();
        assertThat(SuggestionSearchImpl.where(new SuggestionCriteria(3, null, null, null, 0, 50), parameters))
                .isEqualTo(" where o.projectId = :projectId and o.mergedIntoId is null");
        assertThat(parameters).containsOnlyKeys("projectId");
    }

    @Test
    void verdictFilterLooksAtTheLatestFinishedVerification() {
        Map<String, Object> parameters = new LinkedHashMap<>();
        String where = SuggestionSearchImpl.where(new SuggestionCriteria(3, RecommendationStatus.VERIFIED,
                RecommendationKind.CREATE_INDEX, VerdictCode.IMPROVES, 0, 50), parameters);

        assertThat(where).contains("o.status = :status", "o.kind = :kind", "d.verdict = :verdict", "not exists");
        assertThat(parameters).containsEntry("verdict", VerdictCode.IMPROVES)
                .containsEntry("done", VerificationStatus.DONE)
                .containsEntry("status", RecommendationStatus.VERIFIED)
                .containsEntry("kind", RecommendationKind.CREATE_INDEX);
    }
}
