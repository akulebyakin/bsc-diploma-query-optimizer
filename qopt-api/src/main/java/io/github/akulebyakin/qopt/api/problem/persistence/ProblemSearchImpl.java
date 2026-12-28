package io.github.akulebyakin.qopt.api.problem.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * JPQL of {@link ProblemSearch}. The list reads the view {@code v_problem_list} (one row per problem with its latest
 * detection) and joins the evidence entities by the detection key, so a page costs one query plus the count, for 1 or
 * for 200 rows. Only the filters that are set become predicates; sort keys come from an enum, never from the request
 * text. The sample request is native SQL over the workload tables, which have no entities in this service.
 */
class ProblemSearchImpl implements ProblemSearch {

    private static final String FROM = """
             from ProblemListView v
             left join NPlusOneEvidenceEntity n
                    on n.id.problemId = v.problemId and n.id.analysisRunId = v.lastRunId
             left join FullScanEvidenceEntity s
                    on s.id.problemId = v.problemId and s.id.analysisRunId = v.lastRunId
            """;
    private static final String SELECT_ROW = "select new " + ProblemRow.class.getName() + "(v, n, s)";

    private static final String SAMPLE_SQL = """
            WITH target AS (SELECT fingerprint_id, endpoint_id, project_id FROM problem WHERE id = :problemId),
                 req AS (SELECT e.request_id
                           FROM statement_event e
                           JOIN statement_text t ON t.id = e.statement_text_id
                           JOIN target ON t.fingerprint_id = target.fingerprint_id
                          WHERE e.project_id = target.project_id AND e.request_id IS NOT NULL
                            AND e.endpoint_id IS NOT DISTINCT FROM target.endpoint_id
                          GROUP BY e.request_id
                          ORDER BY count(*) DESC, e.request_id
                          LIMIT 1),
                 sample AS (SELECT row_number() OVER (ORDER BY e.started_at, e.id) AS position,
                                   count(*) OVER () AS statements,
                                   t.fingerprint_id = target.fingerprint_id AS repeated
                              FROM statement_event e
                              JOIN statement_text t ON t.id = e.statement_text_id
                              JOIN req ON req.request_id = e.request_id
                             CROSS JOIN target
                             WHERE e.project_id = target.project_id
                             ORDER BY e.started_at, e.id
                             LIMIT :maxSample)
            SELECT r.n_plus_one_threshold, s.statements, s.repeated
              FROM (SELECT 1) one
              LEFT JOIN analysis_run r ON r.id = :analysisRunId
              LEFT JOIN sample s ON true
             ORDER BY s.position
            """;

    /**
     * Executions of each problem's statement per part of the window: at its endpoint, or at every endpoint for a finding
     * that is not tied to one (an eager association, a duplicate index, Open Session in View).
     */
    private static final String ACTIVITY_SQL = """
            SELECT p.id, x.bucket, count(*)
              FROM problem p
              JOIN statement_text t ON t.fingerprint_id = p.fingerprint_id AND t.project_id = p.project_id
              JOIN statement_event e ON e.statement_text_id = t.id AND e.project_id = p.project_id
                                    AND (p.endpoint_id IS NULL OR e.endpoint_id = p.endpoint_id)
             CROSS JOIN LATERAL (SELECT CAST(floor(extract(epoch FROM e.started_at - CAST(:fromAt AS timestamptz))
                                                   / :step) AS integer) AS bucket) x
             WHERE p.id IN (:problemIds) AND e.started_at >= CAST(:fromAt AS timestamptz) AND x.bucket < :buckets
             GROUP BY p.id, x.bucket
             ORDER BY p.id, x.bucket
            """;

    /**
     * The worker stores the text of a top statement on one line and cut to 120 characters (SqlShapes.shorten), so the
     * same is done to the recorded texts here. The event check keeps a query of another endpoint with the same first
     * characters out; a finding is enough when the events have been deleted since.
     */
    private static final String TOP_STATEMENTS_SQL = """
            WITH target AS (SELECT project_id, endpoint_id FROM problem WHERE id = :problemId),
                 text AS (SELECT t.id, t.fingerprint_id, t.project_id, t.normalized_sql,
                                 btrim(regexp_replace(t.normalized_sql, '\\s+', ' ', 'g')) AS flat
                            FROM statement_text t
                            JOIN target ON target.project_id = t.project_id),
                 short AS (SELECT id, fingerprint_id, project_id, normalized_sql,
                                  CASE WHEN length(flat) <= 120 THEN flat ELSE left(flat, 119) || '…' END AS sql
                             FROM text)
            SELECT DISTINCT s.sql, s.normalized_sql, s.fingerprint_id, p.id
              FROM short s
             CROSS JOIN target
              LEFT JOIN problem p ON p.fingerprint_id = s.fingerprint_id AND p.project_id = s.project_id
                                 AND p.endpoint_id = target.endpoint_id AND p.type <> 'CHATTY_REQUEST'
                                 AND EXISTS (SELECT 1 FROM problem_detection d
                                              WHERE d.problem_id = p.id AND d.analysis_run_id = :analysisRunId)
             WHERE s.sql IN (:texts)
               AND (p.id IS NOT NULL
                    OR EXISTS (SELECT 1 FROM statement_event e
                                WHERE e.statement_text_id = s.id AND e.project_id = s.project_id
                                  AND e.endpoint_id = target.endpoint_id))
             ORDER BY s.sql, s.fingerprint_id, s.normalized_sql, p.id
            """;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Page<ProblemRow> search(ProblemCriteria criteria) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        String where = where(criteria, parameters);

        TypedQuery<ProblemRow> rows = entityManager.createQuery(SELECT_ROW + FROM + where + orderBy(criteria),
                ProblemRow.class);
        parameters.forEach(rows::setParameter);
        rows.setFirstResult(Math.multiplyExact(criteria.page(), criteria.size()));
        rows.setMaxResults(criteria.size());

        TypedQuery<Long> count = entityManager.createQuery("select count(v) from ProblemListView v" + where,
                Long.class);
        parameters.forEach(count::setParameter);

        return new PageImpl<>(rows.getResultList(), PageRequest.of(criteria.page(), criteria.size()),
                count.getSingleResult());
    }

    @Override
    public Optional<ProblemRow> findRow(long problemId) {
        return entityManager.createQuery(SELECT_ROW + FROM + " where v.problemId = :problemId", ProblemRow.class)
                .setParameter("problemId", problemId)
                .getResultStream()
                .findFirst();
    }

    @Override
    public List<ProblemRow> findOpenAtEndpoints(long projectId) {
        return entityManager.createQuery(SELECT_ROW + FROM + " where v.projectId = :projectId and v.status = :open"
                        + " and v.endpoint is not null order by v.shareOfEndpointTime desc nulls last, v.problemId",
                        ProblemRow.class)
                .setParameter("projectId", projectId)
                .setParameter("open", ProblemStatus.OPEN)
                .getResultList();
    }

    @Override
    public List<ProblemRow> findSameQuery(long leadProblemId) {
        return entityManager.createQuery(SELECT_ROW + FROM + " where v.leadProblemId = :lead order by v.problemId",
                        ProblemRow.class)
                .setParameter("lead", leadProblemId)
                .getResultList();
    }

    @Override
    public List<ProblemRow> findRows(Collection<Long> problemIds) {
        if (problemIds.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery(SELECT_ROW + FROM + " where v.problemId in :ids order by v.problemId",
                        ProblemRow.class)
                .setParameter("ids", problemIds)
                .getResultList();
    }

    @Override
    public List<TopStatementRow> topStatements(long problemId, long analysisRunId, Collection<String> texts) {
        if (texts.isEmpty()) {
            return List.of();
        }
        Query query = entityManager.createNativeQuery(TOP_STATEMENTS_SQL)
                .setParameter("problemId", problemId)
                .setParameter("analysisRunId", analysisRunId)
                .setParameter("texts", texts);
        List<TopStatementRow> rows = new ArrayList<>();
        for (Object result : query.getResultList()) {
            Object[] row = (Object[]) result;
            rows.add(new TopStatementRow((String) row[0], (String) row[1], ((Number) row[2]).longValue(),
                    row[3] == null ? null : ((Number) row[3]).longValue()));
        }
        return rows;
    }

    @Override
    public Map<Long, Map<String, String>> latestFacts(Collection<Long> problemIds, Collection<String> names) {
        if (problemIds.isEmpty()) {
            return Map.of();
        }
        // the run is the one v_problem_list calls the latest: by start, then by id
        Query query = entityManager.createNativeQuery("""
                        SELECT f.problem_id, f.name, f.value FROM problem_fact f
                         WHERE f.problem_id IN (:problemIds) AND f.name IN (:names)
                           AND f.analysis_run_id = (SELECT r.id FROM problem_detection d
                                                      JOIN analysis_run r ON r.id = d.analysis_run_id
                                                     WHERE d.problem_id = f.problem_id
                                                     ORDER BY r.started_at DESC, r.id DESC LIMIT 1)""")
                .setParameter("problemIds", problemIds)
                .setParameter("names", names);
        Map<Long, Map<String, String>> facts = new LinkedHashMap<>();
        for (Object result : query.getResultList()) {
            Object[] row = (Object[]) result;
            facts.computeIfAbsent(((Number) row[0]).longValue(), id -> new LinkedHashMap<>())
                    .put((String) row[1], (String) row[2]);
        }
        return facts;
    }

    @Override
    public List<ProblemFactRow> facts(long problemId, long analysisRunId) {
        Query query = entityManager.createNativeQuery("""
                        SELECT name, label, value, unit FROM problem_fact
                         WHERE problem_id = :problemId AND analysis_run_id = :analysisRunId
                         ORDER BY position""")
                .setParameter("problemId", problemId)
                .setParameter("analysisRunId", analysisRunId);
        List<ProblemFactRow> facts = new ArrayList<>();
        for (Object result : query.getResultList()) {
            Object[] row = (Object[]) result;
            facts.add(new ProblemFactRow((String) row[0], (String) row[1], (String) row[2], (String) row[3]));
        }
        return facts;
    }

    @Override
    public List<TraceMeasureRow> traceMeasures(long problemId) {
        Query query = entityManager.createNativeQuery("""
                        WITH m AS (
                            SELECT t.analysis_run_id, r.finished_at, t.requests, t.executions,
                                   t.endpoint_statements, t.max_batch_size,
                                   EXISTS (SELECT 1 FROM problem_detection d
                                            WHERE d.problem_id = t.problem_id
                                              AND d.analysis_run_id = t.analysis_run_id) AS detected
                            FROM problem_trace_measure t
                            JOIN analysis_run r ON r.id = t.analysis_run_id
                            WHERE t.problem_id = :problemId),
                        first AS (SELECT min(analysis_run_id) AS id FROM m WHERE detected)
                        SELECT m.analysis_run_id, m.finished_at, m.requests, m.executions, m.endpoint_statements,
                               m.max_batch_size
                        FROM m, first
                        WHERE m.analysis_run_id = first.id
                           OR m.analysis_run_id = (SELECT max(analysis_run_id) FROM m WHERE analysis_run_id > first.id)
                        ORDER BY m.analysis_run_id""")
                .setParameter("problemId", problemId);
        List<TraceMeasureRow> rows = new ArrayList<>();
        for (Object result : query.getResultList()) {
            Object[] row = (Object[]) result;
            rows.add(new TraceMeasureRow(((Number) row[0]).longValue(), instant(row[1]),
                    ((Number) row[2]).longValue(), ((Number) row[3]).longValue(), ((Number) row[4]).longValue(),
                    ((Number) row[5]).intValue()));
        }
        return rows;
    }

    /** A {@code timestamptz} of a native query, whatever Java type the driver and Hibernate chose for it. */
    static Instant instant(Object value) {
        if (value instanceof Instant i) {
            return i;
        }
        if (value instanceof OffsetDateTime o) {
            return o.toInstant();
        }
        if (value instanceof Timestamp t) {
            return t.toInstant();
        }
        throw new IllegalStateException("unexpected timestamp type " + (value == null ? null : value.getClass()));
    }

    @Override
    public RequestSample requestSample(long problemId, long analysisRunId) {
        Query query = entityManager.createNativeQuery(SAMPLE_SQL)
                .setParameter("problemId", problemId)
                .setParameter("analysisRunId", analysisRunId)
                .setParameter("maxSample", MAX_SAMPLE);
        Integer threshold = null;
        int statements = 0;
        List<Boolean> repeated = new ArrayList<>();
        for (Object result : query.getResultList()) {
            Object[] row = (Object[]) result;
            if (row[0] != null) {
                threshold = ((Number) row[0]).intValue();
            }
            if (row[1] != null) {
                statements = ((Number) row[1]).intValue();
                repeated.add((Boolean) row[2]);
            }
        }
        return new RequestSample(threshold, statements, repeated);
    }

    @Override
    public List<ActivityRow> activity(Collection<Long> problemIds, Instant from, long bucketSeconds, int buckets) {
        if (problemIds.isEmpty()) {
            return List.of();
        }
        Query query = entityManager.createNativeQuery(ACTIVITY_SQL)
                .setParameter("fromAt", OffsetDateTime.ofInstant(from, ZoneOffset.UTC))
                .setParameter("step", (double) bucketSeconds)
                .setParameter("buckets", buckets)
                .setParameter("problemIds", problemIds);
        List<ActivityRow> rows = new ArrayList<>();
        for (Object result : query.getResultList()) {
            Object[] row = (Object[]) result;
            rows.add(new ActivityRow(((Number) row[0]).longValue(), ((Number) row[1]).intValue(),
                    ((Number) row[2]).longValue()));
        }
        return rows;
    }

    /** The problem has a fix in the plan or one that works live, also when no analysis finds it any more (ADR 0107). */
    private static final String PLANNED =
            "cast(sql('EXISTS (SELECT 1 FROM fix_plan_item i WHERE i.problem_id = ?)', v.problemId) as Boolean) = true";

    /** Predicates of the set filters; the values go into {@code parameters}, never into the JPQL text. */
    static String where(ProblemCriteria criteria, Map<String, Object> parameters) {
        StringBuilder where = new StringBuilder(" where v.projectId = :projectId");
        parameters.put("projectId", criteria.projectId());
        if (criteria.endpoint() != null) {
            where.append(" and v.endpoint = :endpoint");
            parameters.put("endpoint", criteria.endpoint());
        }
        if (criteria.type() != null) {
            where.append(" and v.type = :type");
            parameters.put("type", criteria.type());
        }
        if (criteria.status() != null) {
            where.append(" and v.status = :status");
            parameters.put("status", criteria.status());
        }
        if (criteria.detectedFrom() != null) {
            where.append(" and (v.lastDetectedAt >= :detectedFrom or v.status <> :open or ").append(PLANNED).append(')');
            parameters.put("detectedFrom", criteria.detectedFrom());
            parameters.put("open", ProblemStatus.OPEN);
        }
        if (criteria.search() != null) {
            where.append(" and (lower(v.statementSql) like :search escape '\\'")
                    .append(" or lower(v.endpoint) like :search escape '\\'")
                    .append(" or lower(v.className) like :search escape '\\'")
                    .append(" or lower(v.methodName) like :search escape '\\')");
            parameters.put("search", "%" + escapeLike(criteria.search().toLowerCase(Locale.ROOT)) + "%");
        }
        return where.toString();
    }

    static String orderBy(ProblemCriteria criteria) {
        // a share that was not measured comes last in both directions; findings of one query stay together (ADR 0074)
        String direction = (criteria.ascending() ? " asc" : " desc") + " nulls last";
        String first = criteria.sort() == ProblemSort.CALLS ? "v.calls" : "v.shareOfEndpointTime";
        String second = criteria.sort() == ProblemSort.CALLS ? "v.shareOfEndpointTime" : "v.calls";
        return " order by " + first + direction + ", " + second + direction
                + ", v.leadProblemId asc, case when v.problemId = v.leadProblemId then 0 else 1 end asc, v.problemId asc";
    }

    /** Escapes the wildcards of LIKE ({@code \}, {@code %}, {@code _}) so that the search text matches literally. */
    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
