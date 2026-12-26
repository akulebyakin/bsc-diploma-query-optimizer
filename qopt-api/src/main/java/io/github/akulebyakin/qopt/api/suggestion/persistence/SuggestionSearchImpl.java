package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * JPQL of {@link SuggestionSearch}. The problem facts come from {@code v_problem_list} and the full-scan evidence of the
 * latest detection, joined by key; the verdict filter is a correlated subquery on the latest finished verification.
 */
class SuggestionSearchImpl implements SuggestionSearch {

    private static final String PROBLEM_JOINS = """
             left join ProblemListView v on v.problemId = o.problemId
             left join FullScanEvidenceEntity s
                    on s.id.problemId = o.problemId and s.id.analysisRunId = v.lastRunId
            """;
    private static final String PROBLEM_FACTS = "(%s, v.statementSql, s.tableName, s.scanFilter, v.subject)";
    private static final String SELECT_LIST = "select new " + SuggestionRow.class.getName() + PROBLEM_FACTS.formatted("o")
            + " from RecommendationOverviewView o" + PROBLEM_JOINS;
    private static final String SELECT_DETAIL = "select new " + SuggestionRow.class.getName() + PROBLEM_FACTS.formatted("o, r")
            + " from RecommendationOverviewView o join RecommendationEntity r on r.id = o.recommendationId"
            + PROBLEM_JOINS;

    /** The suggestion's latest finished verification has the verdict {@code :verdict}. */
    private static final String LATEST_VERDICT_IS = """
             and exists (select 1 from VerificationVerdictEntity d join d.run x
                          where x.recommendation.id = o.recommendationId and x.status = :done
                            and d.verdict = :verdict
                            and not exists (select 1 from VerificationVerdictEntity d2 join d2.run y
                                             where y.recommendation.id = x.recommendation.id and y.status = :done
                                               and (y.finishedAt > x.finishedAt
                                                    or (y.finishedAt = x.finishedAt and y.id > x.id))))
            """;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Page<SuggestionRow> search(SuggestionCriteria criteria) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        String where = where(criteria, parameters);

        TypedQuery<SuggestionRow> rows = entityManager.createQuery(SELECT_LIST + where
                + " order by o.recommendationId", SuggestionRow.class);
        parameters.forEach(rows::setParameter);
        rows.setFirstResult(Math.multiplyExact(criteria.page(), criteria.size()));
        rows.setMaxResults(criteria.size());

        TypedQuery<Long> count = entityManager.createQuery("select count(o) from RecommendationOverviewView o" + where,
                Long.class);
        parameters.forEach(count::setParameter);

        return new PageImpl<>(rows.getResultList(), PageRequest.of(criteria.page(), criteria.size()),
                count.getSingleResult());
    }

    @Override
    public List<SuggestionRow> findCurrentRows(long projectId) {
        return entityManager.createQuery(SELECT_LIST + " where o.projectId = :projectId and o.mergedIntoId is null"
                        + " and o.status <> :rejected order by o.recommendationId", SuggestionRow.class)
                .setParameter("projectId", projectId)
                .setParameter("rejected", RecommendationStatus.REJECTED)
                .getResultList();
    }

    @Override
    public Optional<SuggestionRow> findRow(long recommendationId) {
        return entityManager.createQuery(SELECT_DETAIL + " where o.recommendationId = :id", SuggestionRow.class)
                .setParameter("id", recommendationId)
                .getResultStream()
                .findFirst();
    }

    @Override
    public List<SuggestionRow> findRowsOfProblem(long problemId) {
        // its own suggestions and the index suggestions it is linked to; merged duplicates are left out (ADR 0034)
        return entityManager.createQuery(SELECT_DETAIL + " where o.mergedIntoId is null and (o.problemId = :problemId"
                        + " or exists (select 1 from RecommendationProblemEntity l"
                        + " where l.id.recommendationId = o.recommendationId and l.id.problemId = :problemId))"
                        + " order by o.recommendationId", SuggestionRow.class)
                .setParameter("problemId", problemId)
                .getResultList();
    }

    @Override
    public List<SuggestionRow> findRowsOfProject(long projectId, Collection<Long> recommendationIds) {
        if (recommendationIds.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery(SELECT_DETAIL + " where o.projectId = :projectId and o.recommendationId in :ids"
                        + " order by o.recommendationId", SuggestionRow.class)
                .setParameter("projectId", projectId)
                .setParameter("ids", recommendationIds)
                .getResultList();
    }

    @Override
    public List<SuggestionRow> findRowsOfProblems(Collection<Long> problemIds) {
        if (problemIds.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery(SELECT_LIST + " where o.mergedIntoId is null and (o.problemId in :problemIds"
                        + " or exists (select 1 from RecommendationProblemEntity l"
                        + " where l.id.recommendationId = o.recommendationId and l.id.problemId in :problemIds))"
                        + " order by o.recommendationId", SuggestionRow.class)
                .setParameter("problemIds", problemIds)
                .getResultList();
    }

    @Override
    public List<FinishedVerification> finishedVerifications(Collection<Long> recommendationIds) {
        if (recommendationIds.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery("select new " + FinishedVerification.class.getName()
                        + "(x.recommendation.id, x.id, x.finishedAt, d.verdict, d.ratio, sv.beforeMedianNs,"
                        + " sv.afterMedianNs)"
                        + " from VerificationVerdictEntity d join d.run x"
                        + " left join VerificationSummaryView sv on sv.verificationRunId = x.id"
                        + " where x.recommendation.id in :ids and x.status = :done"
                        + " order by x.finishedAt desc, x.id desc", FinishedVerification.class)
                .setParameter("ids", recommendationIds)
                .setParameter("done", VerificationStatus.DONE)
                .getResultList();
    }

    @Override
    public List<HistoryRow> history(Collection<Long> recommendationIds) {
        if (recommendationIds.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery("select new " + HistoryRow.class.getName()
                        + "(h.recommendation.id, h.id, h.oldStatus, h.newStatus, h.changedAt, u.fullNameMasked,"
                        + " h.reason)"
                        + " from StatusHistoryEntity h left join UserAccountMaskedView u on u.id = h.changedBy.id"
                        + " where h.recommendation.id in :ids order by h.changedAt, h.id", HistoryRow.class)
                .setParameter("ids", recommendationIds)
                .getResultList();
    }

    @Override
    public List<LinkedProblem> linkedProblems(Collection<Long> recommendationIds) {
        if (recommendationIds.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery("select new " + LinkedProblem.class.getName()
                        + "(l.id.recommendationId, l.id.problemId)"
                        + " from RecommendationProblemEntity l where l.id.recommendationId in :ids"
                        + " order by l.id.problemId", LinkedProblem.class)
                .setParameter("ids", recommendationIds)
                .getResultList();
    }

    static String where(SuggestionCriteria criteria, Map<String, Object> parameters) {
        // merged duplicates are not listed (ADR 0034); their detail still opens by id
        StringBuilder where = new StringBuilder(" where o.projectId = :projectId and o.mergedIntoId is null");
        parameters.put("projectId", criteria.projectId());
        if (criteria.status() != null) {
            where.append(" and o.status = :status");
            parameters.put("status", criteria.status());
        }
        if (criteria.kind() != null) {
            where.append(" and o.kind = :kind");
            parameters.put("kind", criteria.kind());
        }
        if (criteria.verdict() != null) {
            where.append(LATEST_VERDICT_IS);
            parameters.put("verdict", criteria.verdict());
            parameters.put("done", VerificationStatus.DONE);
        }
        return where.toString();
    }
}
