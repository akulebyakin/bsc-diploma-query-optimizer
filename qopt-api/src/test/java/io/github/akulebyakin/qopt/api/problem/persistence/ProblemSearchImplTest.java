package io.github.akulebyakin.qopt.api.problem.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

import org.junit.jupiter.api.Test;

class ProblemSearchImplTest {

    @Test
    void onlyTheSetFiltersBecomePredicatesAndValuesStayParameters() {
        Map<String, Object> parameters = new LinkedHashMap<>();
        String where = ProblemSearchImpl.where(new ProblemCriteria(7, null, null, null, null, null,
                ProblemSort.SHARE, false, 0, 50), parameters);

        assertThat(where).isEqualTo(" where v.projectId = :projectId");
        assertThat(parameters).containsExactly(Map.entry("projectId", 7L));
    }

    @Test
    void everyFilterHasItsPredicate() {
        Map<String, Object> parameters = new LinkedHashMap<>();
        Instant from = Instant.parse("2026-11-24T00:00:00Z");
        String where = ProblemSearchImpl.where(new ProblemCriteria(7, "GET /owners", ProblemType.FULL_SCAN,
                ProblemStatus.OPEN, from, "Owner_%", ProblemSort.CALLS, true, 2, 10), parameters);

        assertThat(where).contains("v.endpoint = :endpoint", "v.type = :type", "v.status = :status",
                "v.lastDetectedAt >= :detectedFrom", "lower(v.statementSql) like :search escape '\\'")
                .doesNotContain("Owner");
        assertThat(parameters).containsEntry("endpoint", "GET /owners").containsEntry("type", ProblemType.FULL_SCAN)
                .containsEntry("status", ProblemStatus.OPEN).containsEntry("detectedFrom", from)
                .containsEntry("search", "%owner\\_\\%%");
    }

    private static final String SAME_QUERY = ", v.leadProblemId asc,"
            + " case when v.problemId = v.leadProblemId then 0 else 1 end asc, v.problemId asc";

    @Test
    void orderIsBySortKeyThenTheOtherMetricThenId() {
        assertThat(ProblemSearchImpl.orderBy(criteria(ProblemSort.SHARE, false)))
                .isEqualTo(" order by v.shareOfEndpointTime desc nulls last, v.calls desc nulls last" + SAME_QUERY);
        assertThat(ProblemSearchImpl.orderBy(criteria(ProblemSort.CALLS, true)))
                .isEqualTo(" order by v.calls asc nulls last, v.shareOfEndpointTime asc nulls last" + SAME_QUERY);
    }

    @Test
    void likeWildcardsAreEscaped() {
        assertThat(ProblemSearchImpl.escapeLike("a\\b%c_d")).isEqualTo("a\\\\b\\%c\\_d");
    }

    private static ProblemCriteria criteria(ProblemSort sort, boolean ascending) {
        return new ProblemCriteria(1, null, null, null, null, null, sort, ascending, 0, 50);
    }
}
