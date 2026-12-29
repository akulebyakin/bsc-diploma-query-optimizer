-- Synthetic request times of the demo projects for the "demo" profile only. NOT production data and NOT experiment
-- results: every number is made up (docs/database/test-data.md). Statements: docs/database/sql/22_test_data_requests.sql
-- without its psql commands; TestDataScriptTest keeps the two in step. Runs after R__test_data.sql and
-- R__test_data_checks.sql (repeatable migrations run in the order of their descriptions) and may run again.

-- every request of the demo projects gets a total time: its database time plus 2 to 25 ms in the application; every
-- fourth one comes from a test run. An existing demo database keeps its moved dates (refresh-demo-dates.sql).
INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns, database_ns,
                           statement_count)
SELECT s.project_id, s.request_id, (array_agg(s.endpoint_id ORDER BY s.started_at DESC, s.id DESC))[1],
       CASE WHEN x.n % 4 = 0 THEN 'TESTS' ELSE 'APPLICATION' END, min(s.started_at),
       sum(s.duration_ns) + 2000000 + x.n % 24 * 1000000, sum(s.duration_ns), count(*)
  FROM statement_event s
  JOIN project p ON p.id = s.project_id AND p.name IN ('petclinic-demo', 'orders-service')
 CROSS JOIN LATERAL (SELECT ascii(right(s.request_id, 1)) * 7 + ascii(left(right(s.request_id, 2), 1)) * 3 AS n) AS x
 WHERE s.request_id IS NOT NULL AND s.endpoint_id IS NOT NULL
 GROUP BY s.project_id, s.request_id, x.n
ON CONFLICT (project_id, request_id) DO UPDATE SET source = EXCLUDED.source, duration_ns = EXCLUDED.duration_ns;

SELECT rebuild_endpoint_hourly(id) FROM project WHERE name IN ('petclinic-demo', 'orders-service');
SELECT rebuild_query_hourly(id) FROM project WHERE name IN ('petclinic-demo', 'orders-service');
