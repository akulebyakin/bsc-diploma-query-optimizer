package io.github.akulebyakin.qopt.api.problem.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails.RelatedProblem;
import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails.TopQuery;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import org.junit.jupiter.api.Test;

/** Which fix a repeated query of a chatty request shows (ADR 0081). */
class TopQueryFixTest {

    private static final RelatedProblem CAUSE = new RelatedProblem(1, ProblemType.EAGER_FETCH, "Eager", true);
    private static final RelatedProblem REPEAT = new RelatedProblem(2, ProblemType.N_PLUS_ONE, "Repeated", false);
    private static final TopQuery QUERY = new TopQuery(21, "select 1", List.of(CAUSE, REPEAT));

    private static SuggestionItem fix(long id, long problemId, RecommendationStatus status, VerdictCode verdict,
            Double speedup) {
        return new SuggestionItem(id, problemId, "t", RecommendationKind.N_PLUS_ONE_FIX, status, "Fix " + id, verdict,
                speedup, null, null, null, null, List.of(problemId), null);
    }

    @Test
    void theFasterProvenFixWinsAndItsFindingIsTheOneToOpen() {
        var dto = ProblemMapper.toTopQuery(QUERY, List.of(
                fix(5, 2, RecommendationStatus.UNVERIFIED, null, null),
                fix(6, 2, RecommendationStatus.VERIFIED, VerdictCode.IMPROVES, 2.0),
                fix(7, 2, RecommendationStatus.VERIFIED, VerdictCode.IMPROVES, 4.6),
                fix(8, 2, RecommendationStatus.REJECTED, VerdictCode.IMPROVES, 9.0),
                fix(9, 99, RecommendationStatus.VERIFIED, VerdictCode.IMPROVES, 9.0)));
        assertThat(dto.suggestion().id()).isEqualTo(7);
        assertThat(dto.problem().id()).isEqualTo(2);
    }

    @Test
    void anUntestedFixComesBeforeOneThatDidNotHelp() {
        var dto = ProblemMapper.toTopQuery(QUERY, List.of(
                fix(5, 2, RecommendationStatus.VERIFIED, VerdictCode.DEGRADES, 0.5),
                fix(6, 2, RecommendationStatus.UNVERIFIED, null, null)));
        assertThat(dto.suggestion().id()).isEqualTo(6);
    }

    @Test
    void withoutAFixTheLikelyCauseIsLinked() {
        var dto = ProblemMapper.toTopQuery(QUERY, List.of());
        assertThat(dto.suggestion()).isNull();
        assertThat(dto.problem().id()).isEqualTo(1);
        assertThat(ProblemMapper.toTopQuery(new TopQuery(1, "select 2", List.of()), List.of()).problem()).isNull();
    }
}
