-- ADR 0074 (findings of the system test of 2026-12-25, issues #367, #373, #374, #384).
--   * A share of endpoint time can be unknown: NULL instead of 0 for problems that no endpoint or query time measures.
--   * v_problem_list ranks an unknown share last and names the lead problem of a query and the subject of a finding.
--   * v_verification_summary gives the time of one replayed request instead of a whole measured run.
-- Security checklist (docs/database/security.md section 3): no new object. CREATE OR REPLACE VIEW keeps the owner and
-- the rights of both views; the new columns hold ids, a count, and table, index or attribute names (no personal data).

ALTER TABLE problem_detection ALTER COLUMN share_of_endpoint_time DROP NOT NULL;
COMMENT ON COLUMN problem_detection.share_of_endpoint_time IS
    'Share of the endpoint''s database time, 0..1 (US2.4); NULL = not measured';

-- these checks stored a fixed 0; the next analysis measures the paged query
UPDATE problem_detection d SET share_of_endpoint_time = NULL
  FROM problem p
 WHERE p.id = d.problem_id AND d.share_of_endpoint_time = 0
   AND p.type IN ('EAGER_FETCH', 'IN_MEMORY_PAGINATION', 'OPEN_SESSION_IN_VIEW', 'DUPLICATE_INDEX');

-- Problem list (US5.1) with the metrics of the latest run that found each problem and its rank inside the
-- endpoint by share of time (US2.4). A share of NULL was not measured and ranks last (ADR 0074).
-- lead_problem_id: findings of one query at one endpoint with the same status belong together; the lead is the one
-- closest to the cause (rows read for a page, repeated or unbounded reads, then the count, then the scan). A problem
-- without an endpoint leads itself. subject: what the finding is about, for its title (association, collection,
-- index or table of the evidence).
CREATE OR REPLACE VIEW v_problem_list AS
WITH latest AS (
    SELECT DISTINCT ON (d.problem_id)
           d.problem_id, d.analysis_run_id, d.calls, d.total_duration_ns, d.share_of_endpoint_time
      FROM problem_detection d
      JOIN analysis_run r ON r.id = d.analysis_run_id
     ORDER BY d.problem_id, r.started_at DESC, r.id DESC
)
SELECT p.id                     AS problem_id,
       p.project_id,
       p.type,
       p.status,
       e.name                   AS endpoint,
       f.fingerprint_sql        AS statement_sql,
       l.class_name, l.method_name, l.line_number,
       latest.analysis_run_id   AS last_run_id,
       latest.calls,
       latest.total_duration_ns,
       latest.share_of_endpoint_time,
       rank() OVER (PARTITION BY p.project_id, p.endpoint_id
                    ORDER BY latest.share_of_endpoint_time DESC NULLS LAST) AS rank_in_endpoint,
       p.first_detected_at,
       p.last_detected_at,
       CASE WHEN p.endpoint_id IS NULL THEN p.id
            ELSE first_value(p.id) OVER (PARTITION BY p.project_id, p.endpoint_id, p.fingerprint_id, p.status
                 ORDER BY CASE p.type WHEN 'IN_MEMORY_PAGINATION' THEN 1 WHEN 'N_PLUS_ONE' THEN 2
                                      WHEN 'REPEATED_QUERY' THEN 3 WHEN 'UNBOUNDED_RESULT' THEN 4
                                      WHEN 'PAGE_COUNT_SCAN' THEN 5 WHEN 'FULL_SCAN' THEN 6 ELSE 7 END, p.id)
       END                      AS lead_problem_id,
       (SELECT t.value FROM problem_fact t
         WHERE t.problem_id = p.id AND t.analysis_run_id = latest.analysis_run_id
           AND t.name = CASE p.type WHEN 'EAGER_FETCH' THEN 'association' WHEN 'IN_MEMORY_PAGINATION' THEN 'collection'
                                    WHEN 'DUPLICATE_INDEX' THEN 'duplicate_index' ELSE 'table' END
         ORDER BY t.position LIMIT 1) AS subject
  FROM problem p
  JOIN latest ON latest.problem_id = p.id
  JOIN query_fingerprint f ON f.id = p.fingerprint_id
  LEFT JOIN endpoint e ON e.id = p.endpoint_id
  LEFT JOIN code_location l ON l.id = p.code_location_id;

-- Before / after comparison of every finished verification (US5.2). Median and p95 are computed from the raw
-- measured runs (warm-up runs excluded), so they are never stored twice. A measured run repeats the workload to reach
-- the minimum run time, so the times are divided by the requests of one run (repetitions x parameter sets, from the
-- evidence) and stand for one request; the ratio and its interval do not change (ADR 0074).
CREATE OR REPLACE VIEW v_verification_summary AS
WITH stats AS (
    SELECT m.verification_run_id,
           m.variant,
           count(*)                                                    AS runs,
           percentile_cont(0.5)  WITHIN GROUP (ORDER BY m.duration_ns) AS median_ns,
           percentile_cont(0.95) WITHIN GROUP (ORDER BY m.duration_ns) AS p95_ns,
           avg(m.statement_count)                                      AS avg_statements
      FROM verification_measurement m
     WHERE NOT m.is_warmup
     GROUP BY m.verification_run_id, m.variant
)
SELECT v.id                  AS verification_run_id,
       v.project_id,
       v.recommendation_id,
       v.status,
       v.finished_at,
       b.runs                AS before_runs,
       b.median_ns / n.requests AS before_median_ns,
       b.p95_ns / n.requests AS before_p95_ns,
       a.runs                AS after_runs,
       a.median_ns / n.requests AS after_median_ns,
       a.p95_ns / n.requests AS after_p95_ns,
       b.avg_statements      AS before_avg_statements,
       a.avg_statements      AS after_avg_statements,
       d.verdict,
       d.ratio,
       1 / d.ratio           AS speedup,
       1 / d.ci_upper        AS speedup_ci_lower,
       1 / d.ci_lower        AS speedup_ci_upper,
       d.baseline_cv,
       v.latency_ms,
       n.requests            AS requests_per_run
  FROM verification_run v
 CROSS JOIN LATERAL (
        SELECT greatest(1, coalesce((v.evidence ->> 'repetitionsPerRun')::integer, 1)
                           * coalesce((v.evidence #>> '{statements,0,parameterSets}')::integer, 1)) AS requests) n
  LEFT JOIN stats b ON b.verification_run_id = v.id AND b.variant = 'BEFORE'
  LEFT JOIN stats a ON a.verification_run_id = v.id AND a.variant = 'AFTER'
  LEFT JOIN verification_verdict d ON d.verification_run_id = v.id;
