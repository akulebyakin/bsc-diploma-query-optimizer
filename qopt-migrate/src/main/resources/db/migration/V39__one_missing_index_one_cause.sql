-- ADR 0085 (one missing index is one cause).
--   * v_problem_list: findings that the same missing index explains share one lead, also across queries and endpoints.
-- Security checklist (docs/database/security.md section 3): no new object. CREATE OR REPLACE VIEW keeps the owner and
-- the rights of the view; no new column. The view reads recommendation and recommendation_problem with its owner's
-- rights and shows of them only which problems belong together (ids).

-- Problem list (US5.1) with the metrics of the latest run that found each problem and its rank inside the
-- endpoint by share of time (US2.4). A share of NULL was not measured and ranks last (ADR 0074).
-- query_lead: findings of one query at one endpoint with the same status belong together; the lead is the one
-- closest to the cause (rows read for a page, repeated or unbounded reads, then the count, then the scan). A problem
-- without an endpoint leads itself.
-- lead_problem_id: groups led by a scan or a count, and duplicate indexes, are merged when they have the same
-- CREATE INDEX suggestion (ADR 0085); the group of the problem the suggestion is verified on leads. Other groups keep
-- their lead, because an index does not remove their cause.
-- subject: what the finding is about, for its title (association, collection, index or table of the evidence).
CREATE OR REPLACE VIEW v_problem_list AS
WITH latest AS (
    SELECT DISTINCT ON (d.problem_id)
           d.problem_id, d.analysis_run_id, d.calls, d.total_duration_ns, d.share_of_endpoint_time
      FROM problem_detection d
      JOIN analysis_run r ON r.id = d.analysis_run_id
     ORDER BY d.problem_id, r.started_at DESC, r.id DESC
), query_lead AS (
    SELECT p.id, p.project_id, p.type, p.status,
           CASE WHEN p.endpoint_id IS NULL THEN p.id
                ELSE first_value(p.id) OVER (PARTITION BY p.project_id, p.endpoint_id, p.fingerprint_id, p.status
                     ORDER BY CASE p.type WHEN 'IN_MEMORY_PAGINATION' THEN 1 WHEN 'N_PLUS_ONE' THEN 2
                                          WHEN 'REPEATED_QUERY' THEN 3 WHEN 'UNBOUNDED_RESULT' THEN 4
                                          WHEN 'PAGE_COUNT_SCAN' THEN 5 WHEN 'FULL_SCAN' THEN 6 ELSE 7 END, p.id)
           END AS lead_id
      FROM problem p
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
     WHERE lead.type IN ('FULL_SCAN', 'PAGE_COUNT_SCAN', 'DUPLICATE_INDEX')
     GROUP BY q.lead_id
), cause AS (
    SELECT q.id,
           CASE WHEN m.recommendation_id IS NULL THEN q.lead_id
                ELSE first_value(q.lead_id) OVER (PARTITION BY m.recommendation_id, q.status
                     ORDER BY (q.id = r.problem_id) DESC, (lead.type = 'DUPLICATE_INDEX'), q.lead_id, q.id)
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
       (SELECT t.value FROM problem_fact t
         WHERE t.problem_id = p.id AND t.analysis_run_id = latest.analysis_run_id
           AND t.name = CASE p.type WHEN 'EAGER_FETCH' THEN 'association' WHEN 'IN_MEMORY_PAGINATION' THEN 'collection'
                                    WHEN 'DUPLICATE_INDEX' THEN 'duplicate_index' ELSE 'table' END
         ORDER BY t.position LIMIT 1) AS subject
  FROM problem p
  JOIN latest ON latest.problem_id = p.id
  JOIN cause ON cause.id = p.id
  JOIN query_fingerprint f ON f.id = p.fingerprint_id
  LEFT JOIN endpoint e ON e.id = p.endpoint_id
  LEFT JOIN code_location l ON l.id = p.code_location_id;
