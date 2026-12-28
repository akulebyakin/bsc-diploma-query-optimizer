-- 04_views.sql - views that simplify the queries of the user interface, masked views for personal data and one
-- materialized view for the endpoint trend. Run as app_admin after 03_functions_triggers.sql. The overview has the
-- column merged_into_id that V20 appends (ADR 0034).
\set ON_ERROR_STOP on
SET search_path = public;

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
-- endpoint by share of time (US2.4). A share of NULL was not measured and ranks last (ADR 0074).
-- query_lead: findings of one query at one endpoint with the same status belong together; the lead is the one
-- closest to the cause (rows read for a page, repeated or unbounded reads, then the count, then the scan). A problem
-- without an endpoint leads itself.
-- lead_problem_id: groups led by a scan or a count, duplicate indexes and foreign keys without index are merged when they have the same
-- CREATE INDEX suggestion (ADR 0085); the group of the problem the suggestion is verified on leads. Other groups keep
-- their lead, because an index does not remove their cause.
-- A held connection that Open Session in View causes is led by the finding about that setting (ADR 0098).
-- subject: what the finding is about, for its title (association, collection, index or table of the evidence), and in
-- which service, if the project has several (ADR 0098).
CREATE VIEW v_problem_list AS
WITH latest AS (
    SELECT DISTINCT ON (d.problem_id)
           d.problem_id, d.analysis_run_id, d.calls, d.total_duration_ns, d.share_of_endpoint_time
      FROM problem_detection d
      JOIN analysis_run r ON r.id = d.analysis_run_id
     ORDER BY d.problem_id, r.started_at DESC, r.id DESC
), setting AS (
    -- held connections and the Open Session in View of their service, which causes them
    SELECT h.id, min(o.id) AS lead_id
      FROM problem h
      JOIN latest hl ON hl.problem_id = h.id
      JOIN problem_fact c ON c.problem_id = h.id AND c.analysis_run_id = hl.analysis_run_id
                         AND c.name = 'cause_type' AND c.value = 'OPEN_SESSION_IN_VIEW'
      LEFT JOIN problem_fact hs ON hs.problem_id = h.id AND hs.analysis_run_id = hl.analysis_run_id
                               AND hs.name = 'service'
      JOIN problem o ON o.project_id = h.project_id AND o.type = c.value AND o.status = h.status
      JOIN latest ol ON ol.problem_id = o.id
      LEFT JOIN problem_fact os ON os.problem_id = o.id AND os.analysis_run_id = ol.analysis_run_id
                               AND os.name = 'service'
     WHERE h.type = 'HELD_CONNECTION' AND os.value IS NOT DISTINCT FROM hs.value
     GROUP BY h.id
), query_lead AS (
    SELECT p.id, p.project_id, p.type, p.status,
           CASE WHEN s.lead_id IS NOT NULL THEN s.lead_id
                WHEN p.endpoint_id IS NULL THEN p.id
                ELSE first_value(p.id) OVER (PARTITION BY p.project_id, p.endpoint_id, p.fingerprint_id, p.status,
                                                          s.lead_id
                     ORDER BY CASE p.type WHEN 'IN_MEMORY_PAGINATION' THEN 1 WHEN 'N_PLUS_ONE' THEN 2
                                          WHEN 'REPEATED_QUERY' THEN 3 WHEN 'UNBOUNDED_RESULT' THEN 4
                                          WHEN 'PAGE_COUNT_SCAN' THEN 5 WHEN 'FULL_SCAN' THEN 6 ELSE 7 END, p.id)
           END AS lead_id
      FROM problem p
      LEFT JOIN setting s ON s.id = p.id
     WHERE EXISTS (SELECT 1 FROM latest l WHERE l.problem_id = p.id)
), missing_index AS (
    -- the newest index suggestion of each group of a query
    SELECT q.lead_id, max(s.recommendation_id) AS recommendation_id
      FROM query_lead q
      JOIN query_lead lead ON lead.id = q.lead_id
      JOIN (SELECT r.problem_id, r.id AS recommendation_id
              FROM recommendation r WHERE r.kind = 'CREATE_INDEX' AND r.merged_into_id IS NULL
            UNION ALL
            SELECT l.problem_id, l.recommendation_id
              FROM recommendation_problem l
              JOIN recommendation r ON r.id = l.recommendation_id AND r.merged_into_id IS NULL) s
        ON s.problem_id = q.id
     WHERE lead.type IN ('FULL_SCAN', 'PAGE_COUNT_SCAN', 'DUPLICATE_INDEX', 'FK_WITHOUT_INDEX')
     GROUP BY q.lead_id
), cause AS (
    SELECT q.id,
           CASE WHEN m.recommendation_id IS NULL THEN q.lead_id
                ELSE first_value(q.lead_id) OVER (PARTITION BY m.recommendation_id, q.status
                     ORDER BY (q.id = r.problem_id) DESC, (lead.type IN ('DUPLICATE_INDEX', 'FK_WITHOUT_INDEX')), q.lead_id, q.id)
           END AS lead_id
      FROM query_lead q
      JOIN query_lead lead ON lead.id = q.lead_id
      LEFT JOIN missing_index m ON m.lead_id = q.lead_id
      LEFT JOIN recommendation r ON r.id = m.recommendation_id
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
       cause.lead_id            AS lead_problem_id,
       (SELECT string_agg(t.value, ' in ' ORDER BY t.name = 'service') FROM problem_fact t
         WHERE t.problem_id = p.id AND t.analysis_run_id = latest.analysis_run_id
           AND t.name IN (CASE p.type WHEN 'EAGER_FETCH' THEN 'association' WHEN 'IN_MEMORY_PAGINATION' THEN 'collection'
                                      WHEN 'DUPLICATE_INDEX' THEN 'duplicate_index'
                                      WHEN 'FK_WITHOUT_INDEX' THEN 'foreign_key' ELSE 'table' END,
                          'service')) AS subject
  FROM problem p
  JOIN latest ON latest.problem_id = p.id
  JOIN cause ON cause.id = p.id
  JOIN query_fingerprint f ON f.id = p.fingerprint_id
  LEFT JOIN endpoint e ON e.id = p.endpoint_id
  LEFT JOIN code_location l ON l.id = p.code_location_id;

-- Before / after comparison of every finished verification (US5.2). Median and p95 are computed from the raw
-- measured runs (warm-up runs excluded), so they are never stored twice. A measured run repeats the workload to reach
-- the minimum run time, so the times are divided by the requests of one run (repetitions x parameter sets, from the
-- evidence) and stand for one request; the ratio and its interval do not change (ADR 0074).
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
       lv.requested_by,
       r.merged_into_id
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
