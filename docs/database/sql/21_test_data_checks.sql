-- 21_test_data_checks.sql - synthetic examples of the checks of batch 1 (C03-C09, docs/checks/README.md) for the
-- demo projects of 20_test_data.sql. NOT production data and NOT experiment results: every number is made up
-- (../test-data.md). It only adds rows, so it can be loaded into a database that already holds 20_test_data.sql and
-- has been used (the demo account of docs/demo-account.md): nothing that experts did is changed.
-- Times are taken from the newest analysis run of each project, so the examples fit a database whose dates were
-- moved by scripts/demo/refresh-demo-dates.sql; the new problems belong to that run, like the worker stores them.
-- Facts (problem_fact) use the names, labels and advice texts of the worker's checks (qopt-worker, package
-- analysis.checks), as a real analysis run stores them.
-- Run as app_admin after 20_test_data.sql. In the application the same statements are
-- db/testdata-checks/R__test_data_checks.sql (profile demo; TestDataScriptTest keeps the two in step).
\set ON_ERROR_STOP on
SET search_path = public;
BEGIN;

DO $$
BEGIN
    IF (SELECT count(*) FROM project WHERE name IN ('petclinic-demo', 'orders-service')) <> 2 THEN
        RAISE EXCEPTION 'the demo projects of 20_test_data.sql are missing: load it first';
    END IF;
    IF (SELECT count(*) FROM problem_type WHERE code IN ('REPEATED_QUERY', 'CHATTY_REQUEST', 'WRITE_ONE_BY_ONE',
            'SEQUENCE_PER_ROW', 'PAGE_COUNT_SCAN', 'UNBOUNDED_RESULT', 'DUPLICATE_INDEX')) <> 7 THEN
        RAISE EXCEPTION 'the problem types of the check catalog are missing: apply the migrations first';
    END IF;
    IF EXISTS (SELECT 1 FROM problem p JOIN project j ON j.id = p.project_id
                WHERE j.name IN ('petclinic-demo', 'orders-service')
                  AND p.type NOT IN ('N_PLUS_ONE', 'FULL_SCAN')) THEN
        RAISE EXCEPTION 'the check examples are already loaded';
    END IF;
END $$;

SET LOCAL qopt.status_reason = 'test data';
SELECT set_config('qopt.current_user_id', id::text, true) FROM user_account WHERE email = 'olga.admin@example.org';

-- the newest analysis run of each demo project: the new problems are its findings
CREATE TEMP TABLE check_run ON COMMIT DROP AS
SELECT DISTINCT ON (r.project_id) j.name AS project, r.project_id, r.id AS run_id, r.started_at, r.finished_at
  FROM analysis_run r JOIN project j ON j.id = r.project_id
 WHERE j.name IN ('petclinic-demo', 'orders-service')
 ORDER BY r.project_id, r.started_at DESC, r.id DESC;

-- ---------------------------------------------------------------- orders-service: new endpoints, code, SQL texts
INSERT INTO endpoint (project_id, name)
SELECT c.project_id, e.name
  FROM (VALUES ('POST /orders/import'), ('GET /products/export')) AS e(name)
  JOIN check_run c ON c.project = 'orders-service';

INSERT INTO code_location (project_id, class_name, method_name, line_number)
SELECT c.project_id, l.cls, l.mth, l.line
  FROM (VALUES ('com.example.orders.CurrencyService', 'findAll', 22),
               ('com.example.orders.ImportService', 'importLines', 73),
               ('com.example.orders.ProductController', 'export', 34)) AS l(cls, mth, line)
  JOIN check_run c ON c.project = 'orders-service';

CREATE TEMP TABLE check_sql (tag text, fp_sql text, sql text) ON COMMIT DROP;
INSERT INTO check_sql VALUES
 ('order_by_id',   'select o.id,o.created_at,o.total,o.customer_id from orders o where o.id=?', 'select o1_0.id,o1_0.created_at,o1_0.total,o1_0.customer_id from orders o1_0 where o1_0.id=?'),
 ('currencies',    'select c.code,c.rate from currencies c', 'select c1_0.code,c1_0.rate from currencies c1_0'),
 ('item_nextval',  'select nextval(?)', 'select nextval(?)'),
 ('insert_item',   'insert into order_items (order_id,product_id,quantity,id) values (?,?,?,?)', 'insert into order_items (order_id,product_id,quantity,id) values (?,?,?,?)'),
 ('products_all',  'select p.id,p.sku,p.name,p.price from products p', 'select p1_0.id,p1_0.sku,p1_0.name,p1_0.price from products p1_0');

INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
SELECT c.project_id, encode(sha256(convert_to(s.fp_sql, 'UTF8')), 'hex'), s.fp_sql
  FROM check_sql s JOIN check_run c ON c.project = 'orders-service';

INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
SELECT c.project_id, encode(sha256(convert_to(s.sql, 'UTF8')), 'hex'), s.sql, f.id
  FROM check_sql s JOIN check_run c ON c.project = 'orders-service'
  JOIN query_fingerprint f ON f.project_id = c.project_id AND f.fingerprint_sql = s.fp_sql;

CREATE TEMP TABLE check_ids ON COMMIT DROP AS
SELECT s.tag, t.id AS text_id, t.fingerprint_id
  FROM check_sql s JOIN check_run c ON c.project = 'orders-service'
  JOIN statement_text t ON t.project_id = c.project_id AND t.normalized_sql = s.sql
UNION ALL
SELECT 'items_by_order', t.id, t.fingerprint_id
  FROM check_run c JOIN statement_text t ON t.project_id = c.project_id
 WHERE c.project = 'orders-service' AND t.normalized_sql LIKE 'select i1_0.order_id,%';

-- ---------------------------------------------------------------- orders-service: one batch of traffic
-- 15 x GET /orders/{id}: the order, the items, the currency table 3 or 4 times (no parameter: C03)
--  6 x POST /orders/import: the order, then per line nextval + insert, JDBC batch size 1 (C05, C06);
--      28, 31, 34, 37, 40, 43 lines = 57-87 statements per request (C04)
--  8 x GET /products/export: all products without LIMIT (C08)
INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name, collector_version, dropped_events, statement_count)
SELECT c.project_id, c.started_at - interval '15 minutes', c.started_at - interval '15 minutes' - interval '150 milliseconds',
       1, 'orders', '0.1.0', 0, 15 * 6 + (6 + 2 * (28 + 31 + 34 + 37 + 40 + 43)) + 8
  FROM check_run c WHERE c.project = 'orders-service';

CREATE TEMP VIEW check_batch AS
SELECT b.id, b.project_id FROM ingest_batch b JOIN check_run c ON c.project_id = b.project_id
 WHERE c.project = 'orders-service' AND b.received_at = c.started_at - interval '15 minutes';

INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT b.project_id, b.id, i.text_id, e.id, l.id, 'req-order-' || r,
       c.started_at - interval '25 minutes' + r * interval '7 seconds' + q.k * interval '1 millisecond',
       CASE q.tag WHEN 'currencies' THEN 420000 + (r % 5) * 30000 ELSE 190000 + ((r + q.k) % 7) * 10000 END,
       CASE q.tag WHEN 'currencies' THEN '[]' ELSE '[{"type":"INTEGER"}]' END::jsonb, 1, true
  FROM check_run c JOIN check_batch b ON b.project_id = c.project_id
  CROSS JOIN generate_series(1, 15) AS r
  CROSS JOIN (VALUES (1, 'order_by_id', 'get'), (2, 'currencies', 'findAll'), (3, 'items_by_order', 'get'),
                     (4, 'currencies', 'findAll'), (5, 'currencies', 'findAll')) AS q(k, tag, mth)
  JOIN check_ids i ON i.tag = q.tag
  JOIN endpoint e ON e.project_id = c.project_id AND e.name = 'GET /orders/{id}'
  JOIN code_location l ON l.project_id = c.project_id AND l.method_name = q.mth
 WHERE c.project = 'orders-service';
-- (a fourth read of the currency table in every even request)
INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT b.project_id, b.id, i.text_id, e.id, l.id, 'req-order-' || r,
       c.started_at - interval '25 minutes' + r * interval '7 seconds' + 6 * interval '1 millisecond',
       410000 + (r % 3) * 20000, '[]', 1, true
  FROM check_run c JOIN check_batch b ON b.project_id = c.project_id
  CROSS JOIN generate_series(1, 15) AS r
  JOIN check_ids i ON i.tag = 'currencies'
  JOIN endpoint e ON e.project_id = c.project_id AND e.name = 'GET /orders/{id}'
  JOIN code_location l ON l.project_id = c.project_id AND l.method_name = 'findAll'
 WHERE c.project = 'orders-service' AND r % 2 = 0;

INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT b.project_id, b.id, i.text_id, e.id, l.id, 'req-import-' || r,
       c.started_at - interval '22 minutes' + r * interval '20 seconds' + (2 * n + s.k) * interval '1 millisecond',
       CASE s.tag WHEN 'item_nextval' THEN 140000 + ((r + n) % 5) * 10000 ELSE 260000 + ((r * n) % 9) * 15000 END,
       CASE s.tag WHEN 'item_nextval' THEN '[{"type":"STRING","lengthBucket":"SHORT"}]'
            ELSE '[{"type":"INTEGER"},{"type":"INTEGER"},{"type":"INTEGER"},{"type":"INTEGER"}]' END::jsonb,
       1, true
  FROM check_run c JOIN check_batch b ON b.project_id = c.project_id
  CROSS JOIN generate_series(1, 6) AS r
  CROSS JOIN LATERAL generate_series(1, 25 + 3 * r) AS n
  CROSS JOIN (VALUES (0, 'item_nextval'), (1, 'insert_item')) AS s(k, tag)
  JOIN check_ids i ON i.tag = s.tag
  JOIN endpoint e ON e.project_id = c.project_id AND e.name = 'POST /orders/import'
  JOIN code_location l ON l.project_id = c.project_id AND l.method_name = 'importLines'
 WHERE c.project = 'orders-service';

INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT b.project_id, b.id, i.text_id, e.id, l.id, 'req-' || x.kind || '-' || r,
       c.started_at - interval '22 minutes' + r * interval '20 seconds' + x.offs,
       x.dur + (r % 4) * 3000000, x.params::jsonb, 1, true
  FROM check_run c JOIN check_batch b ON b.project_id = c.project_id
  CROSS JOIN (VALUES ('import', 'order_by_id', 'POST /orders/import', 'importLines', 6, interval '0', 200000::bigint, '[{"type":"INTEGER"}]'),
                     ('export', 'products_all', 'GET /products/export', 'export', 8, interval '9 seconds', 118000000, '[]')
             ) AS x(kind, tag, ep, mth, cnt, offs, dur, params)
  CROSS JOIN LATERAL generate_series(1, x.cnt) AS r
  JOIN check_ids i ON i.tag = x.tag
  JOIN endpoint e ON e.project_id = c.project_id AND e.name = x.ep
  JOIN code_location l ON l.project_id = c.project_id AND l.method_name = x.mth
 WHERE c.project = 'orders-service';

-- the currency table is read 3 times in odd requests and 4 times in even ones: 15 requests, 52 reads, 37 repeats
UPDATE ingest_batch b SET statement_count = (SELECT count(*) FROM statement_event s WHERE s.batch_id = b.id)
  FROM check_batch cb WHERE cb.id = b.id;

-- ---------------------------------------------------------------- problems of the newest runs
-- x.subject: what makes the problem unique besides type, statement and endpoint (index name; endpoint for C04)
CREATE TEMP TABLE check_problem (project text, type text, fp_sql text, ep text, mth text, subject text) ON COMMIT DROP;
INSERT INTO check_problem VALUES
 ('orders-service', 'REPEATED_QUERY',   'select c.code,c.rate from currencies c', 'GET /orders/{id}', 'findAll', NULL),
 ('orders-service', 'CHATTY_REQUEST',   'select nextval(?)', 'POST /orders/import', 'importLines', 'endpoint'),
 ('orders-service', 'WRITE_ONE_BY_ONE', 'insert into order_items (order_id,product_id,quantity,id) values (?,?,?,?)', 'POST /orders/import', 'importLines', NULL),
 ('orders-service', 'SEQUENCE_PER_ROW', 'select nextval(?)', 'POST /orders/import', 'importLines', NULL),
 ('orders-service', 'UNBOUNDED_RESULT', 'select p.id,p.sku,p.name,p.price from products p', 'GET /products/export', 'export', NULL),
 ('petclinic-demo', 'PAGE_COUNT_SCAN',  'select count(o.id) from owners o where o.last_name like ? escape ?', 'GET /owners', 'processFindForm', NULL),
 ('petclinic-demo', 'DUPLICATE_INDEX',  'select p.id,p.name,p.birth_date,p.type_id from pets p where p.owner_id=?', NULL, 'showOwner', 'public.pets_name_idx1'),
 ('petclinic-demo', 'DUPLICATE_INDEX',  'select v.id,v.first_name,v.last_name from vets v', NULL, 'showVetList', 'public.vets_last_name_idx1');

INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id, code_location_id, first_detected_at, last_detected_at)
SELECT c.project_id,
       encode(sha256(convert_to(x.project || x.type || x.fp_sql || coalesce(x.ep, '') || coalesce(x.subject, ''), 'UTF8')), 'hex'),
       x.type, f.id,
       (SELECT id FROM endpoint WHERE project_id = c.project_id AND name = x.ep),
       (SELECT min(id) FROM code_location WHERE project_id = c.project_id AND method_name = x.mth),
       c.finished_at, c.finished_at
  FROM check_problem x
  JOIN check_run c ON c.project = x.project
  JOIN query_fingerprint f ON f.project_id = c.project_id AND f.fingerprint_sql = x.fp_sql;

CREATE TEMP VIEW check_problem_ids AS
SELECT p.id AS problem_id, p.project_id, c.run_id, x.*
  FROM check_problem x
  JOIN check_run c ON c.project = x.project
  JOIN problem p ON p.project_id = c.project_id AND p.problem_key =
       encode(sha256(convert_to(x.project || x.type || x.fp_sql || coalesce(x.ep, '') || coalesce(x.subject, ''), 'UTF8')), 'hex');

-- calls and time as the checks count them, from the statements of each problem's endpoint and fingerprint
-- (C04 counts the whole endpoint; C09 has no endpoint and takes all executions of its statement)
INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns, share_of_endpoint_time)
SELECT x.problem_id, x.run_id, x.project_id, m.calls, m.total,
       CASE WHEN x.ep IS NULL THEN 0 ELSE round(m.total::numeric / ep.total, 4) END
  FROM check_problem_ids x
  LEFT JOIN endpoint e ON e.project_id = x.project_id AND e.name = x.ep
  CROSS JOIN LATERAL (
        SELECT count(*) AS calls, sum(s.duration_ns) AS total
          FROM statement_event s JOIN statement_text t ON t.id = s.statement_text_id
          JOIN query_fingerprint f ON f.id = t.fingerprint_id
         WHERE s.project_id = x.project_id
           AND (x.type = 'CHATTY_REQUEST' OR f.fingerprint_sql = x.fp_sql)
           AND (x.ep IS NULL OR s.endpoint_id = e.id)) AS m
  LEFT JOIN LATERAL (
        SELECT sum(s.duration_ns) AS total FROM statement_event s WHERE s.endpoint_id = e.id) AS ep ON true;

-- evidence: the facts of each check, in the worker's order and wording
INSERT INTO problem_fact (problem_id, analysis_run_id, position, name, label, value, unit)
SELECT x.problem_id, x.run_id, v.pos, v.name, v.label, v.value, NULL
  FROM check_problem_ids x
  JOIN (VALUES
    ('REPEATED_QUERY', NULL, 1, 'repeats_max', 'Executions in one request (max)', '4'),
    ('REPEATED_QUERY', NULL, 2, 'repeats_median', 'Executions in one request (median)', '3'),
    ('REPEATED_QUERY', NULL, 3, 'affected_requests', 'Requests with repeats', '15'),
    ('REPEATED_QUERY', NULL, 4, 'redundant_executions', 'Executions that repeat an earlier one', '37'),
    ('REPEATED_QUERY', NULL, 5, 'advice', 'Fix', 'Read the result once per request and reuse it (a local variable, a request-scoped bean or the second-level cache).'),
    ('REPEATED_QUERY', NULL, 6, 'no_suggestion_reason', 'Why no verified suggestion', 'The fix removes executions in application code; the replay measures SQL statements, so the effect is the count of removed executions.'),

    ('CHATTY_REQUEST', NULL, 1, 'statements_median', 'Statements per request (median)', '72'),
    ('CHATTY_REQUEST', NULL, 2, 'statements_max', 'Statements per request (max)', '87'),
    ('CHATTY_REQUEST', NULL, 3, 'requests', 'Requests', '6'),
    ('CHATTY_REQUEST', NULL, 4, 'distinct_statements', 'Different statements', '3'),
    ('CHATTY_REQUEST', NULL, 5, 'threshold', 'Threshold (median)', '20'),
    ('CHATTY_REQUEST', NULL, 6, 'top_1', 'Repeated statement 1', '35.5 per request: select nextval(?)'),
    ('CHATTY_REQUEST', NULL, 7, 'top_2', 'Repeated statement 2', '35.5 per request: insert into order_items (order_id,product_id,quantity,id) values (?,?,?,?)'),
    ('CHATTY_REQUEST', NULL, 8, 'top_3', 'Repeated statement 3', '1.0 per request: select o1_0.id,o1_0.created_at,o1_0.total,o1_0.customer_id from orders o1_0 where o1_0.id=?'),
    ('CHATTY_REQUEST', NULL, 9, 'advice', 'Fix', 'Start with the most repeated statements: a statement repeated per row of an earlier result is an N+1 load (batch fetching or a fetch join), an identical repeat can be read once, and a write per row can be batched.'),
    ('CHATTY_REQUEST', NULL, 10, 'no_suggestion_reason', 'Why no verified suggestion', 'This is a triage finding for the whole endpoint; the fixes belong to the problems of its statements.'),

    ('WRITE_ONE_BY_ONE', NULL, 1, 'statement_kind', 'Statement', 'INSERT'),
    ('WRITE_ONE_BY_ONE', NULL, 2, 'table', 'Table', 'order_items'),
    ('WRITE_ONE_BY_ONE', NULL, 3, 'repeats_max', 'Executions in one request (max)', '43'),
    ('WRITE_ONE_BY_ONE', NULL, 4, 'repeats_median', 'Executions in one request (median)', '35.5'),
    ('WRITE_ONE_BY_ONE', NULL, 5, 'affected_requests', 'Requests', '6'),
    ('WRITE_ONE_BY_ONE', NULL, 6, 'jdbc_batch_size', 'JDBC batch size', '1'),
    ('WRITE_ONE_BY_ONE', NULL, 7, 'advice', 'Fix', 'Enable JDBC batching: spring.jpa.properties.hibernate.jdbc.batch_size (10 to 50) and hibernate.order_inserts=true. With GenerationType.IDENTITY Hibernate cannot batch inserts; use a SEQUENCE key with a pooled optimizer.'),
    ('WRITE_ONE_BY_ONE', NULL, 8, 'no_suggestion_reason', 'Why no verified suggestion', 'The fix is a configuration change for writes; the replay runs SELECT statements only (ADR 0032), so it cannot measure it.'),

    ('SEQUENCE_PER_ROW', NULL, 1, 'calls_max', 'Sequence calls in one request (max)', '43'),
    ('SEQUENCE_PER_ROW', NULL, 2, 'calls_median', 'Sequence calls in one request (median)', '35.5'),
    ('SEQUENCE_PER_ROW', NULL, 3, 'affected_requests', 'Requests', '6'),
    ('SEQUENCE_PER_ROW', NULL, 4, 'advice', 'Fix', 'Use a pooled optimizer: @SequenceGenerator(allocationSize = 50) and ALTER SEQUENCE ... INCREMENT BY 50, so one call reserves 50 ids. The allocation size and the sequence increment must be equal.'),
    ('SEQUENCE_PER_ROW', NULL, 5, 'no_suggestion_reason', 'Why no verified suggestion', 'The fix is a mapping and sequence change; the replay runs the recorded SELECT statements, so it cannot measure fewer sequence calls.'),

    ('UNBOUNDED_RESULT', NULL, 1, 'estimated_rows', 'Result rows (planner estimate)', '48,250'),
    ('UNBOUNDED_RESULT', NULL, 2, 'threshold', 'Threshold', '1,000'),
    ('UNBOUNDED_RESULT', NULL, 3, 'first_table', 'First table', 'products'),
    ('UNBOUNDED_RESULT', NULL, 4, 'advice', 'Fix', 'Page the result (Pageable, LIMIT) or read fewer columns (a DTO projection). If Hibernate logs HHH000104 or HHH90003004, a collection is fetched with pagination and paged in memory: page the ids first, then fetch the collection for those ids.'),
    ('UNBOUNDED_RESULT', NULL, 5, 'no_suggestion_reason', 'Why no verified suggestion', 'A paged or projected variant changes what the application reads; its SQL is not built by the platform yet (batch 2, query rewrite).'),

    ('PAGE_COUNT_SCAN', NULL, 1, 'table', 'Counted table', 'public.owners'),
    ('PAGE_COUNT_SCAN', NULL, 2, 'table_rows', 'Rows in the table (estimate)', '100,010'),
    ('PAGE_COUNT_SCAN', NULL, 3, 'scan_filter', 'Filter of the scan', '((last_name)::text ~~ $1)'),
    ('PAGE_COUNT_SCAN', NULL, 4, 'paged_statement', 'Paged statement of the same endpoint', 'select o1_0.id,o1_0.first_name,o1_0.last_name from owners o1_0 where o1_0.last_name like ? escape ''\'' offset ? rows fetch first ? rows only'),
    ('PAGE_COUNT_SCAN', NULL, 5, 'advice', 'Fix', 'Every page view counts all matching rows to show the number of pages. Return a Slice instead of a Page (no count query) and show "next" instead of the page count, or use keyset pagination; if the filter is selective, an index helps the count too.'),
    ('PAGE_COUNT_SCAN', NULL, 6, 'no_suggestion_reason', 'Why no verified suggestion', 'Removing the count is a change of the interface (no total number of pages); the platform reports it and does not decide it.'),

    ('DUPLICATE_INDEX', 'public.pets_name_idx1', 1, 'table', 'Table', 'public.pets'),
    ('DUPLICATE_INDEX', 'public.pets_name_idx1', 2, 'duplicate_index', 'Duplicate index', 'public.pets_name_idx1'),
    ('DUPLICATE_INDEX', 'public.pets_name_idx1', 3, 'kept_index', 'Same as', 'public.pets_name_idx'),
    ('DUPLICATE_INDEX', 'public.pets_name_idx1', 4, 'definition', 'Definition of the duplicate', 'CREATE INDEX pets_name_idx1 ON public.pets USING btree (name)'),
    ('DUPLICATE_INDEX', 'public.pets_name_idx1', 5, 'copies', 'Indexes with this definition', '2'),
    ('DUPLICATE_INDEX', 'public.pets_name_idx1', 6, 'advice', 'Fix', 'DROP INDEX public.pets_name_idx1; then find what creates it (for example a schema script without index names that runs on every start, spring.sql.init.mode=always) so it does not come back.'),
    ('DUPLICATE_INDEX', 'public.pets_name_idx1', 7, 'no_suggestion_reason', 'Why no verified suggestion', 'A duplicate index costs time on every write and disk space; the replay measures reads only, so it can show that reads do not get slower, not the gain.'),

    ('DUPLICATE_INDEX', 'public.vets_last_name_idx1', 1, 'table', 'Table', 'public.vets'),
    ('DUPLICATE_INDEX', 'public.vets_last_name_idx1', 2, 'duplicate_index', 'Duplicate index', 'public.vets_last_name_idx1'),
    ('DUPLICATE_INDEX', 'public.vets_last_name_idx1', 3, 'kept_index', 'Same as', 'public.vets_last_name_idx'),
    ('DUPLICATE_INDEX', 'public.vets_last_name_idx1', 4, 'definition', 'Definition of the duplicate', 'CREATE INDEX vets_last_name_idx1 ON public.vets USING btree (last_name)'),
    ('DUPLICATE_INDEX', 'public.vets_last_name_idx1', 5, 'copies', 'Indexes with this definition', '2'),
    ('DUPLICATE_INDEX', 'public.vets_last_name_idx1', 6, 'advice', 'Fix', 'DROP INDEX public.vets_last_name_idx1; then find what creates it (for example a schema script without index names that runs on every start, spring.sql.init.mode=always) so it does not come back.'),
    ('DUPLICATE_INDEX', 'public.vets_last_name_idx1', 7, 'no_suggestion_reason', 'Why no verified suggestion', 'A duplicate index costs time on every write and disk space; the replay measures reads only, so it can show that reads do not get slower, not the gain.')
  ) AS v(type, subject, pos, name, label, value)
    ON v.type = x.type AND v.subject IS NOT DISTINCT FROM (CASE WHEN x.type = 'DUPLICATE_INDEX' THEN x.subject END);

-- the daily endpoint load is read from the materialized view; rebuild it with the new statements
SELECT refresh_endpoint_daily_stats();

COMMIT;
