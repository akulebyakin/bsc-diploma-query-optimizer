-- Views, masked views and the materialized view (docs/database/design.md section 6, security.md section 5, GitHub
-- issue #48). Source: docs/database/sql/04_views.sql without its psql commands (LogicScriptsTest keeps the two in
-- step). Views are read-only for the application; the materialized view is refreshed by its owner app_admin
-- (EndpointStatsRefresher, docs/database/security.md section 1).

-- Users without personal data in clear text (for app_read, support and reports).
CREATE VIEW v_user_account_masked WITH (security_barrier) AS
SELECT u.id,
       mask_email(u.email)        AS email_masked,
       mask_full_name(u.full_name) AS full_name_masked,
       u.is_active,
       u.created_at,
       u.last_login_at,
       coalesce((SELECT array_agg(r.role_code ORDER BY r.role_code) FROM user_role r WHERE r.user_id = u.id),
                '{}')              AS roles
  FROM user_account u;
COMMENT ON VIEW v_user_account_masked IS 'Users with masked e-mail and name; the only user view granted to app_read';

-- Problem list (US5.1) with the metrics of the latest run that found each problem and its rank inside the
-- endpoint by share of time (US2.4).
CREATE VIEW v_problem_list AS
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
                    ORDER BY latest.share_of_endpoint_time DESC) AS rank_in_endpoint,
       p.first_detected_at,
       p.last_detected_at
  FROM problem p
  JOIN latest ON latest.problem_id = p.id
  JOIN query_fingerprint f ON f.id = p.fingerprint_id
  LEFT JOIN endpoint e ON e.id = p.endpoint_id
  LEFT JOIN code_location l ON l.id = p.code_location_id;

-- Before / after comparison of every finished verification (US5.2). Median and p95 are computed from the raw
-- measured runs (warm-up runs excluded), so they are never stored twice.
CREATE VIEW v_verification_summary AS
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
       b.median_ns           AS before_median_ns,
       b.p95_ns              AS before_p95_ns,
       a.runs                AS after_runs,
       a.median_ns           AS after_median_ns,
       a.p95_ns              AS after_p95_ns,
       b.avg_statements      AS before_avg_statements,
       a.avg_statements      AS after_avg_statements,
       d.verdict,
       d.ratio,
       1 / d.ratio           AS speedup,
       1 / d.ci_upper        AS speedup_ci_lower,
       1 / d.ci_lower        AS speedup_ci_upper,
       d.baseline_cv,
       v.latency_ms
  FROM verification_run v
  LEFT JOIN stats b ON b.verification_run_id = v.id AND b.variant = 'BEFORE'
  LEFT JOIN stats a ON a.verification_run_id = v.id AND a.variant = 'AFTER'
  LEFT JOIN verification_verdict d ON d.verification_run_id = v.id;

-- Recommendations with their latest verification (US5.2 list page). Who requested it is shown masked.
CREATE VIEW v_recommendation_overview AS
SELECT r.id AS recommendation_id,
       r.project_id,
       r.problem_id,
       p.type AS problem_type,
       r.kind,
       r.status,
       r.origin,
       r.summary,
       lv.verification_run_id,
       lv.verification_status,
       lv.verdict,
       lv.requested_by
  FROM recommendation r
  JOIN problem p ON p.id = r.problem_id
  LEFT JOIN LATERAL (
        SELECT v.id AS verification_run_id, v.status AS verification_status, d.verdict,
               mask_full_name(u.full_name) AS requested_by
          FROM verification_run v
          LEFT JOIN verification_verdict d ON d.verification_run_id = v.id
          LEFT JOIN user_account u ON u.id = v.requested_by_user_id
         WHERE v.recommendation_id = r.id
         ORDER BY v.requested_at DESC, v.id DESC
         LIMIT 1) lv ON true;

-- Daily load per endpoint (trend after a release, US6.1 context). The table statement_event grows fastest; the
-- aggregate is refreshed by a scheduled job with REFRESH MATERIALIZED VIEW CONCURRENTLY, which needs the unique index.
CREATE MATERIALIZED VIEW mv_endpoint_daily_stats AS
SELECT s.project_id,
       s.endpoint_id,
       (date_trunc('day', s.started_at AT TIME ZONE 'UTC'))::date          AS day_utc,
       count(*)                                                             AS statements,
       count(DISTINCT s.request_id)                                         AS requests,
       sum(s.duration_ns)                                                   AS total_duration_ns,
       percentile_cont(0.95) WITHIN GROUP (ORDER BY s.duration_ns)          AS p95_duration_ns,
       count(*) FILTER (WHERE NOT s.success)                                AS failed_statements
  FROM statement_event s
 WHERE s.endpoint_id IS NOT NULL
 GROUP BY s.project_id, s.endpoint_id, day_utc
WITH NO DATA;
CREATE UNIQUE INDEX mv_endpoint_daily_stats_uq ON mv_endpoint_daily_stats (project_id, endpoint_id, day_utc);

-- Whoever reads a view needs EXECUTE on the functions it calls (the masking functions; new functions are not
-- executable by PUBLIC). V12 restates this grant with the full set of 05_grants.sql.
GRANT EXECUTE ON FUNCTION mask_email(text), mask_full_name(text) TO app_read;
-- The default privileges of V4_1 gave app_write DML on the new views; views are read-only for everybody.
REVOKE INSERT, UPDATE, DELETE ON v_user_account_masked, v_problem_list, v_verification_summary,
    v_recommendation_overview FROM app_write;
