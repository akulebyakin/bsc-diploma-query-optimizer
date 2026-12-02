-- Synthetic test data for the "demo" profile only (spring.flyway.locations of application-demo.yml; GitHub issue
-- #50). NOT production data and NOT experiment results: every number is made up (docs/database/test-data.md).
-- Statements: docs/database/sql/20_test_data.sql without its psql commands (\set, SET search_path, BEGIN/COMMIT;
-- Flyway runs the migration in one transaction); TestDataScriptTest keeps the two in step.
-- Runs as the migration user app_admin, through the normal tables: every trigger fires (history, audit, checks).
-- Repeatable migration: Flyway runs it after all versioned migrations, so the data always fit the newest schema,
-- and later schema migrations of a demo database still apply in order. It runs again only if this file changes;
-- then a demo database that already holds the data must be recreated (docker compose down -v), see the guard.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM project WHERE name = 'petclinic-demo') THEN
        RAISE EXCEPTION 'demo test data are already loaded and R__test_data.sql changed: recreate the demo database';
    END IF;
END $$;

SET LOCAL qopt.status_reason = 'test data';

-- ---------------------------------------------------------------- users and roles
INSERT INTO user_account (email, full_name, password_hash, is_active, last_login_at, created_at, updated_at)
SELECT v.*, now() - interval '180 days', now() - interval '180 days' FROM (VALUES
    ('olga.admin@example.org',    'Olga Administrator', '$2a$12$CioF/5IiVRXKPM6HWtknlePIsKnNmLGarbBUbSOQO6Wde5K.GpGOO', true,  now() - interval '1 hour'),
    ('timur.lead@example.org',    'Timur Lead',         '{bcrypt}$2a$12$OY0d4dgtFGnIHivj1oeylO8BWF.Nl4ZMWo2fvMUjUWzmcAL12fkra', true, now() - interval '2 days'),
    ('dina.dba@example.org',      'Dina Baker',         '$2a$12$dteoQILmampKFOINvOijFezGvIQa5oRnvhHLvHv9ZQXQZQHPKWMde', true,  NULL),
    ('Denis.Dev@Example.org',     'Denis Developer',    '$2a$12$sHjDOeUxnv5QnCNCaW3YDOCW0D5uqBrdF40KAF4f6ySms3E0K7Tl.', true,  now() - interval '3 hours'),
    ('irina.former@example.org',  'Irina Former',       '$2a$12$bloDrhBcEuRbZjHjY6.nm.36r88WzaXZ.2csIZoMeD0uMkkESLP56', false, now() - interval '90 days'),
    ('new.user@example.org',      'Nikolai Van Der Berg', '$2a$12$iTBPx.VO9LshMRwVFzI81uoZJZLsFSyowAJ.E84UAQHAhNm.YNRXa', true, NULL::timestamptz)
) AS v(email, full_name, password_hash, is_active, last_login_at);

-- the following changes are made "by" the administrator (audit_log.actor_user_id)
SELECT set_config('qopt.current_user_id', id::text, true) FROM user_account WHERE email = 'olga.admin@example.org';

INSERT INTO user_role (user_id, role_code, granted_by_user_id)
SELECT u.id, r.role_code, (SELECT id FROM user_account WHERE email = 'olga.admin@example.org')
  FROM (VALUES ('olga.admin@example.org', 'ADMINISTRATOR'),
               ('timur.lead@example.org', 'TECH_LEAD'),
               ('timur.lead@example.org', 'DEVELOPER'),          -- a user with two roles
               ('dina.dba@example.org',   'DBA'),
               ('Denis.Dev@Example.org',  'DEVELOPER'),
               ('irina.former@example.org', 'DEVELOPER')         -- inactive user keeps the role
       ) AS r(email, role_code)
  JOIN user_account u ON u.email = r.email;
-- new.user@example.org has no role yet (edge case)

-- ---------------------------------------------------------------- projects and snapshots
INSERT INTO project (name, token_sha256, created_by_user_id)
SELECT p.name, sha256(convert_to('test-token-' || p.name, 'UTF8')), u.id
  FROM (VALUES ('petclinic-demo'), ('orders-service'), ('empty-project')) AS p(name)
  CROSS JOIN user_account u WHERE u.email = 'olga.admin@example.org';
-- empty-project: registered, no data, no snapshot (edge case)

INSERT INTO database_snapshot (project_id, file_name, file_sha256, size_bytes, server_version, registered_at, registered_by_user_id)
SELECT p.id, s.file_name, encode(sha256(convert_to(s.file_name, 'UTF8')), 'hex'), s.size_bytes, '18.0', now() - s.age,
       (SELECT id FROM user_account WHERE email = 'dina.dba@example.org')
  FROM (VALUES ('petclinic-demo', 'petclinic-2026-11-01.dump', 52428800::bigint, interval '20 days'),
               ('orders-service', 'orders-2026-11-05.dump',    209715200::bigint, interval '15 days'),
               ('orders-service', 'orders-2026-11-20.dump',    230686720::bigint, interval '2 days')
       ) AS s(project, file_name, size_bytes, age)
  JOIN project p ON p.name = s.project;

-- ---------------------------------------------------------------- endpoints, code locations, SQL texts
INSERT INTO endpoint (project_id, name)
SELECT p.id, e.name FROM (VALUES
    ('petclinic-demo', 'GET /owners'), ('petclinic-demo', 'GET /owners/{ownerId}'),
    ('petclinic-demo', 'GET /vets.html'), ('petclinic-demo', 'POST /owners/new'),
    ('orders-service', 'GET /orders'), ('orders-service', 'GET /orders/{id}')) AS e(project, name)
  JOIN project p ON p.name = e.project;

INSERT INTO code_location (project_id, class_name, method_name, line_number)
SELECT p.id, l.cls, l.mth, l.line FROM (VALUES
    ('petclinic-demo', 'org.springframework.samples.petclinic.owner.OwnerController', 'processFindForm', 98),
    ('petclinic-demo', 'org.springframework.samples.petclinic.owner.OwnerController', 'showOwner', 165),
    ('petclinic-demo', 'org.springframework.samples.petclinic.vet.VetController', 'showVetList', 51),
    ('petclinic-demo', 'org.springframework.samples.petclinic.owner.OwnerController', 'processCreationForm', -1),  -- no line info
    ('orders-service', 'com.example.orders.OrderController', 'list', 40),
    ('orders-service', 'com.example.orders.OrderController', 'get', 57)) AS l(project, cls, mth, line)
  JOIN project p ON p.name = l.project;

-- fingerprints and the normalized texts that belong to them (two texts share one fingerprint: IN-list lengths)
CREATE TEMP TABLE seed_sql (project text, tag text, fp_sql text, sql text) ON COMMIT DROP;
INSERT INTO seed_sql VALUES
 ('petclinic-demo', 'owners_by_name', 'select o.id,o.first_name,o.last_name from owners o where o.last_name like ? escape ?', 'select o1_0.id,o1_0.first_name,o1_0.last_name from owners o1_0 where o1_0.last_name like ? escape ''\'''),
 ('petclinic-demo', 'owners_count',   'select count(o.id) from owners o where o.last_name like ? escape ?', 'select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape ''\'''),
 ('petclinic-demo', 'pets_by_owner',  'select p.id,p.name,p.birth_date,p.type_id from pets p where p.owner_id=?', 'select p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,p1_0.type_id from pets p1_0 where p1_0.owner_id=?'),
 ('petclinic-demo', 'visits_by_pet',  'select v.pet_id,v.id,v.visit_date,v.description from visits v where v.pet_id=? order by v.visit_date', 'select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id=? order by v1_0.visit_date'),
 ('petclinic-demo', 'vets',           'select v.id,v.first_name,v.last_name from vets v', 'select v1_0.id,v1_0.first_name,v1_0.last_name from vets v1_0'),
 ('petclinic-demo', 'specialties',    'select s.vet_id,s.specialty_id from vet_specialties s where s.vet_id in (?)', 'select s1_0.vet_id,s1_0.specialty_id from vet_specialties s1_0 where s1_0.vet_id in (?,?)'),
 ('petclinic-demo', 'specialties_6',  'select s.vet_id,s.specialty_id from vet_specialties s where s.vet_id in (?)', 'select s1_0.vet_id,s1_0.specialty_id from vet_specialties s1_0 where s1_0.vet_id in (?,?,?,?,?,?)'),
 ('petclinic-demo', 'insert_owner',   'insert into owners (address,city,first_name,last_name,telephone) values (?,?,?,?,?)', 'insert into owners (address,city,first_name,last_name,telephone,id) values (?,?,?,?,?,default)'),
 ('orders-service', 'orders_by_customer', 'select o.id,o.created_at,o.total from orders o where o.customer_id=? order by o.created_at desc', 'select o1_0.id,o1_0.created_at,o1_0.total from orders o1_0 where o1_0.customer_id=? order by o1_0.created_at desc'),
 ('orders-service', 'items_by_order', 'select i.order_id,i.id,i.product_id,i.quantity from order_items i where i.order_id=?', 'select i1_0.order_id,i1_0.id,i1_0.product_id,i1_0.quantity from order_items i1_0 where i1_0.order_id=?');

INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
SELECT DISTINCT p.id, encode(sha256(convert_to(s.fp_sql, 'UTF8')), 'hex'), s.fp_sql
  FROM seed_sql s JOIN project p ON p.name = s.project;

INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
SELECT p.id, encode(sha256(convert_to(s.sql, 'UTF8')), 'hex'), s.sql, f.id
  FROM seed_sql s JOIN project p ON p.name = s.project
  JOIN query_fingerprint f ON f.project_id = p.id AND f.fingerprint_sql = s.fp_sql;

-- ---------------------------------------------------------------- ingest batches and statements
INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name, collector_version, dropped_events, statement_count)
SELECT p.id, b.recv, b.recv - interval '150 milliseconds', 1, b.app, '0.1.0', b.dropped, b.cnt
  FROM (VALUES ('petclinic-demo', 'petclinic', timestamptz '2026-11-20 10:00:00+00', 0, 640),
               ('petclinic-demo', 'petclinic', timestamptz '2026-11-20 10:05:00+00', 12, 386),  -- queue overflow
               ('petclinic-demo', 'petclinic', timestamptz '2026-11-20 10:10:00+00', 0, 0),      -- empty batch
               ('orders-service', 'orders',    timestamptz '2026-11-21 09:00:00+00', 0, 380)
       ) AS b(project, app, recv, dropped, cnt)
  JOIN project p ON p.name = b.project;

CREATE TEMP TABLE ids ON COMMIT DROP AS
SELECT s.tag, s.project, p.id AS project_id, t.id AS text_id, t.fingerprint_id
  FROM seed_sql s JOIN project p ON p.name = s.project
  JOIN statement_text t ON t.project_id = p.id AND t.normalized_sql = s.sql;

-- helper: the n-th batch of a project
CREATE TEMP VIEW batches AS
SELECT b.id, b.project_id, row_number() OVER (PARTITION BY b.project_id ORDER BY b.received_at) AS n
  FROM ingest_batch b;

-- petclinic, GET /owners: 40 requests, 1 count + 1 owner list + 1 pets query per owner (5 owners) + 12 visit
-- queries (N+1 on visits). Requests 1-40 go to batch 1 (16 statements each = 640 statements).
INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT i.project_id, b.id, i.text_id, e.id, l.id, 'req-owners-' || r,
       timestamptz '2026-11-20 09:55:00+00' + r * interval '5 seconds' + k * interval '2 milliseconds',
       CASE WHEN i.tag = 'owners_by_name' THEN 9000000 + (r % 7) * 250000   -- full scan: about 9 ms
            WHEN i.tag = 'owners_count'   THEN 7000000 + (r % 5) * 200000
            ELSE 180000 + ((r * k) % 11) * 15000 END,                      -- fast repeated statements
       CASE WHEN i.tag IN ('owners_by_name', 'owners_count')
            THEN '[{"type":"STRING","lengthBucket":"SHORT","prefixPattern":true},{"type":"STRING","lengthBucket":"SHORT"}]'::jsonb
            ELSE '[{"type":"INTEGER"}]'::jsonb END,
       1, true
  FROM generate_series(1, 40) AS r
  CROSS JOIN LATERAL (VALUES (1, 'owners_count'), (2, 'owners_by_name'), (3, 'pets_by_owner'), (4, 'pets_by_owner'),
                             (5, 'pets_by_owner'), (6, 'pets_by_owner'), (7, 'pets_by_owner')) AS q0(k, tag)
  JOIN ids i ON i.tag = q0.tag AND i.project = 'petclinic-demo'
  JOIN batches b ON b.project_id = i.project_id AND b.n = 1
  JOIN endpoint e ON e.project_id = i.project_id AND e.name = 'GET /owners'
  JOIN code_location l ON l.project_id = i.project_id AND l.method_name = 'processFindForm';
-- (the pets statements repeat 5 times per request: below the N+1 threshold of 10, the known miss in PLAN.md)

INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT i.project_id, b.id, i.text_id, e.id, l.id, 'req-owners-' || r,
       timestamptz '2026-11-20 09:55:00+00' + r * interval '5 seconds' + (7 + k) * interval '2 milliseconds',
       150000 + ((r + k) % 9) * 20000, '[{"type":"INTEGER"}]', 1, true
  FROM generate_series(1, 40) AS r CROSS JOIN generate_series(1, 9) AS k
  JOIN ids i ON i.tag = 'visits_by_pet' AND i.project = 'petclinic-demo'
  JOIN batches b ON b.project_id = i.project_id AND b.n = 1
  JOIN endpoint e ON e.project_id = i.project_id AND e.name = 'GET /owners'
  JOIN code_location l ON l.project_id = i.project_id AND l.method_name = 'processFindForm';

-- batch 2: 30 requests of GET /owners/{ownerId} with 12 visit queries each (N+1 above the threshold) ...
INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT i.project_id, b.id, i.text_id, e.id, l.id, 'req-owner-' || r,
       timestamptz '2026-11-20 10:01:00+00' + r * interval '6 seconds' + k * interval '1 millisecond',
       160000 + ((r * 3 + k) % 13) * 10000, '[{"type":"INTEGER"}]', 1, true
  FROM generate_series(1, 30) AS r CROSS JOIN generate_series(1, 12) AS k
  JOIN ids i ON i.tag = 'visits_by_pet' AND i.project = 'petclinic-demo'
  JOIN batches b ON b.project_id = i.project_id AND b.n = 2
  JOIN endpoint e ON e.project_id = i.project_id AND e.name = 'GET /owners/{ownerId}'
  JOIN code_location l ON l.project_id = i.project_id AND l.method_name = 'showOwner';

-- ... the parent statement of every such request ...
INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT i.project_id, b.id, i.text_id, e.id, l.id, 'req-owner-' || r,
       timestamptz '2026-11-20 10:01:00+00' + r * interval '6 seconds', 210000, '[{"type":"INTEGER"}]', 1, true
  FROM generate_series(1, 20) AS r
  JOIN ids i ON i.tag = 'pets_by_owner' AND i.project = 'petclinic-demo'
  JOIN batches b ON b.project_id = i.project_id AND b.n = 2
  JOIN endpoint e ON e.project_id = i.project_id AND e.name = 'GET /owners/{ownerId}'
  JOIN code_location l ON l.project_id = i.project_id AND l.method_name = 'showOwner';

-- ... and edge cases: no HTTP request (scheduled job, no endpoint, no request id, no code location),
-- a failed statement, a JDBC batch insert of 3 rows, two IN-list lengths of one fingerprint
INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT i.project_id, b.id, i.text_id,
       (SELECT id FROM endpoint WHERE project_id = i.project_id AND name = x.ep),
       (SELECT id FROM code_location WHERE project_id = i.project_id AND method_name = x.mth),
       x.req, timestamptz '2026-11-20 10:04:00+00' + x.n * interval '1 second', x.dur, x.params::jsonb, x.bs, x.ok
  FROM (VALUES
        (1, 'vets', 'GET /vets.html', 'showVetList', 'req-vets-1', 400000::bigint, '[]', 1, true),
        (2, 'specialties', 'GET /vets.html', 'showVetList', 'req-vets-1', 120000, '[{"type":"INTEGER"},{"type":"INTEGER"}]', 1, true),
        (3, 'specialties_6', 'GET /vets.html', 'showVetList', 'req-vets-2', 130000, '[{"type":"INTEGER"},{"type":"INTEGER"},{"type":"INTEGER"},{"type":"INTEGER"},{"type":"INTEGER"},{"type":"INTEGER"}]', 1, true),
        (4, 'insert_owner', 'POST /owners/new', 'processCreationForm', 'req-new-1', 900000, '[{"type":"STRING"},{"type":"STRING"},{"type":"STRING"},{"type":"STRING"},{"type":"STRING"}]', 3, true),
        (5, 'insert_owner', 'POST /owners/new', 'processCreationForm', 'req-new-2', 0, '[{"type":"STRING"},{"type":"STRING"},{"type":"STRING"},{"type":"STRING"},{"type":"NULL"}]', 1, false),
        (6, 'owners_count', NULL, NULL, NULL, 6500000, '[{"type":"STRING","lengthBucket":"EMPTY"},{"type":"STRING"}]', 1, true)
       ) AS x(n, tag, ep, mth, req, dur, params, bs, ok)
  JOIN ids i ON i.tag = x.tag AND i.project = 'petclinic-demo'
  JOIN batches b ON b.project_id = i.project_id AND b.n = 2;

-- orders-service: 20 requests GET /orders (full scan on orders) with 18 item queries each (N+1)
INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id, request_id,
                             started_at, duration_ns, params, batch_size, success)
SELECT i.project_id, b.id, i.text_id, e.id, l.id, 'req-orders-' || r,
       timestamptz '2026-11-21 08:58:00+00' + r * interval '3 seconds' + k * interval '1 millisecond',
       CASE WHEN k = 0 THEN 25000000 + (r % 4) * 1000000 ELSE 200000 + ((r + k) % 7) * 10000 END,
       '[{"type":"INTEGER"}]', 1, true
  FROM generate_series(1, 20) AS r CROSS JOIN generate_series(0, 18) AS k
  JOIN ids i ON i.project = 'orders-service' AND i.tag = CASE WHEN k = 0 THEN 'orders_by_customer' ELSE 'items_by_order' END
  JOIN batches b ON b.project_id = i.project_id AND b.n = 1
  JOIN endpoint e ON e.project_id = i.project_id AND e.name = 'GET /orders'
  JOIN code_location l ON l.project_id = i.project_id AND l.method_name = 'list';

-- ---------------------------------------------------------------- analysis runs
INSERT INTO analysis_run (project_id, snapshot_id, started_by_user_id, started_at, finished_at, statements, requests,
                          n_plus_one_threshold, full_scan_row_threshold, full_scan_status, full_scan_note,
                          plans_explained, plans_failed)
SELECT p.id, s.id, u.id, a.st, a.st + a.len, a.stm, a.req, a.thr, 10000, a.fss, a.note, a.pe, a.pf
  FROM (VALUES
        ('petclinic-demo', 'petclinic-2026-11-01.dump', 'timur.lead@example.org', timestamptz '2026-11-20 10:20:00+00', interval '4 seconds', 1026::bigint, 74::bigint, 'DONE', NULL, 8, 0, 8),   -- threshold lowered to 8
        ('petclinic-demo', 'petclinic-2026-11-01.dump', 'Denis.Dev@Example.org',  timestamptz '2026-11-21 10:20:00+00', interval '60 seconds', 1026, 74, 'PARTIAL', 'stopped at the planning time limit', 5, 1, 10),
        ('orders-service', NULL, NULL, timestamptz '2026-11-06 12:00:00+00', interval '1 second', 0, 0, 'SKIPPED', 'no snapshot registered at that time', 0, 0, 10),
        ('orders-service', 'orders-2026-11-20.dump', 'dina.dba@example.org', timestamptz '2026-11-21 09:30:00+00', interval '7 seconds', 380, 20, 'DONE', NULL, 2, 0, 10)
       ) AS a(project, snap, email, st, len, stm, req, fss, note, pe, pf, thr)
  JOIN project p ON p.name = a.project
  LEFT JOIN database_snapshot s ON s.project_id = p.id AND s.file_name = a.snap
  LEFT JOIN user_account u ON u.email = a.email;

CREATE TEMP VIEW runs AS
SELECT r.id, r.project_id, row_number() OVER (PARTITION BY r.project_id ORDER BY r.started_at) AS n FROM analysis_run r;

-- ---------------------------------------------------------------- problems
INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id, code_location_id, first_detected_at, last_detected_at)
SELECT p.id, encode(sha256(convert_to(x.project || x.type || x.tag || coalesce(x.ep, ''), 'UTF8')), 'hex'), x.type,
       t.fingerprint_id,
       (SELECT id FROM endpoint WHERE project_id = p.id AND name = x.ep),
       (SELECT id FROM code_location WHERE project_id = p.id AND method_name = x.mth),
       x.first, x.first
  FROM (VALUES
        ('petclinic-demo', 'N_PLUS_ONE', 'visits_by_pet',  'GET /owners/{ownerId}', 'showOwner',       timestamptz '2026-11-20 10:20:04+00'),
        ('petclinic-demo', 'FULL_SCAN',  'owners_by_name', 'GET /owners',           'processFindForm', timestamptz '2026-11-20 10:20:04+00'),
        ('petclinic-demo', 'N_PLUS_ONE', 'visits_by_pet',  'GET /owners',           'processFindForm', timestamptz '2026-11-20 10:20:04+00'),
        ('orders-service', 'FULL_SCAN',  'orders_by_customer', 'GET /orders',       'list',            timestamptz '2026-11-21 09:30:07+00'),
        ('orders-service', 'N_PLUS_ONE', 'items_by_order', 'GET /orders',           'list',            timestamptz '2026-11-21 09:30:07+00')
       ) AS x(project, type, tag, ep, mth, first)
  JOIN project p ON p.name = x.project
  JOIN ids t ON t.project_id = p.id AND t.tag = x.tag;

-- which run found which problem; the third petclinic problem was found by run 1 only
INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns, share_of_endpoint_time)
SELECT pr.id, r.id, pr.project_id, x.calls, x.total, x.share
  FROM (VALUES
        ('petclinic-demo', 'N_PLUS_ONE', 'GET /owners/{ownerId}', 1, 360::bigint, 79200000::bigint, 0.8913),
        ('petclinic-demo', 'N_PLUS_ONE', 'GET /owners/{ownerId}', 2, 360, 79200000, 0.8913),
        ('petclinic-demo', 'FULL_SCAN',  'GET /owners',           1, 40, 385000000, 0.4802),
        ('petclinic-demo', 'FULL_SCAN',  'GET /owners',           2, 40, 385000000, 0.4802),
        ('petclinic-demo', 'N_PLUS_ONE', 'GET /owners',           1, 360, 70200000, 0.0876),
        ('orders-service', 'FULL_SCAN',  'GET /orders',           2, 20, 530000000, 0.6421),
        ('orders-service', 'N_PLUS_ONE', 'GET /orders',           2, 360, 75600000, 0.0916)
       ) AS x(project, type, ep, run_n, calls, total, share)
  JOIN project p ON p.name = x.project
  JOIN endpoint e ON e.project_id = p.id AND e.name = x.ep
  JOIN problem pr ON pr.project_id = p.id AND pr.type = x.type AND pr.endpoint_id = e.id
  JOIN runs r ON r.project_id = p.id AND r.n = x.run_n;

INSERT INTO n_plus_one_evidence (problem_id, analysis_run_id, parent_fingerprint_id, repeat_max, repeat_median, affected_requests)
SELECT d.problem_id, d.analysis_run_id,
       CASE WHEN e.name = 'GET /orders' THEN (SELECT ids.fingerprint_id FROM ids WHERE ids.tag = 'orders_by_customer')
            WHEN e.name = 'GET /owners/{ownerId}' THEN (SELECT ids.fingerprint_id FROM ids WHERE ids.tag = 'pets_by_owner')
            END,                                  -- GET /owners: parent not resolved (NULL, edge case)
       CASE WHEN e.name = 'GET /orders' THEN 18 WHEN e.name = 'GET /owners' THEN 9 ELSE 12 END,
       CASE WHEN e.name = 'GET /orders' THEN 18 WHEN e.name = 'GET /owners' THEN 9 ELSE 12 END,
       CASE WHEN e.name = 'GET /owners/{ownerId}' THEN 30 ELSE 20 END
  FROM problem_detection d JOIN problem p ON p.id = d.problem_id AND p.type = 'N_PLUS_ONE'
  JOIN endpoint e ON e.id = p.endpoint_id;
-- (GET /owners with 9 repeats was found only by run 1, whose threshold was lowered to 8; run 2 uses the default 10)

INSERT INTO full_scan_evidence (problem_id, analysis_run_id, table_schema, table_name, table_rows, plan_rows, scan_filter)
SELECT d.problem_id, d.analysis_run_id, 'public',
       CASE WHEN p.project_id = (SELECT id FROM project WHERE name = 'orders-service') THEN 'orders' ELSE 'owners' END,
       CASE WHEN p.project_id = (SELECT id FROM project WHERE name = 'orders-service') THEN 2500000 ELSE 100010 END,
       CASE WHEN p.project_id = (SELECT id FROM project WHERE name = 'orders-service') THEN 25 ELSE 500 END,
       CASE WHEN p.project_id = (SELECT id FROM project WHERE name = 'orders-service') THEN '(customer_id = $1)'
            ELSE '((last_name)::text ~~ ''a%''::text)' END
  FROM problem_detection d JOIN problem p ON p.id = d.problem_id AND p.type = 'FULL_SCAN';

-- the procedure sets OPEN / NOT_DETECTED after each run (latest runs last)
DO $$
DECLARE r record;
BEGIN
    FOR r IN SELECT id FROM runs WHERE n = 2 ORDER BY id LOOP
        CALL complete_analysis_run(r.id);
    END LOOP;
END $$;

-- ---------------------------------------------------------------- recommendations
INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, origin, summary, before_sql)
SELECT p.project_id, p.id, encode(sha256(convert_to(p.problem_key || x.kind || x.n, 'UTF8')), 'hex'), x.kind, x.origin, x.summary, f.fingerprint_sql
  FROM (VALUES
        ('petclinic-demo', 'FULL_SCAN',  'GET /owners',           'CREATE_INDEX',   'DETECTOR',  1, 'Index on owners(last_name) for prefix search'),
        ('petclinic-demo', 'N_PLUS_ONE', 'GET /owners/{ownerId}', 'N_PLUS_ONE_FIX', 'DETECTOR',  1, 'Batch fetching for Pet.visits'),
        ('orders-service', 'FULL_SCAN',  'GET /orders',           'CREATE_INDEX',   'DETECTOR',  1, 'Index on orders(customer_id, created_at)'),
        ('orders-service', 'N_PLUS_ONE', 'GET /orders',           'N_PLUS_ONE_FIX', 'DETECTOR',  1, 'Fetch order items together with orders'),
        ('orders-service', 'FULL_SCAN',  'GET /orders',           'QUERY_REWRITE',  'ASSISTANT', 2, 'Generated, unverified: limit the order list to the latest 50 rows')
       ) AS x(project, type, ep, kind, origin, n, summary)
  JOIN project pj ON pj.name = x.project
  JOIN endpoint e ON e.project_id = pj.id AND e.name = x.ep
  JOIN problem p ON p.project_id = pj.id AND p.type = x.type AND p.endpoint_id = e.id
  JOIN query_fingerprint f ON f.id = p.fingerprint_id;

INSERT INTO index_recommendation (recommendation_id, table_schema, table_name, index_ddl)
SELECT r.id, 'public', CASE WHEN r.summary LIKE '%owners%' THEN 'owners' ELSE 'orders' END,
       CASE WHEN r.summary LIKE '%owners%'
            THEN 'CREATE INDEX qopt_owners_last_name_idx ON public.owners (last_name text_pattern_ops)'
            ELSE 'CREATE INDEX qopt_orders_customer_created_idx ON public.orders (customer_id, created_at DESC)' END
  FROM recommendation r WHERE r.kind = 'CREATE_INDEX';

INSERT INTO orm_fix_recommendation (recommendation_id, association, parent_table, child_table, fk_column, batch_size,
                                    after_sql_template, after_sql_note, supporting_index_ddl, orm_changes)
SELECT r.id,
       CASE WHEN r.summary LIKE '%Pet.visits%' THEN 'Pet.visits' END,
       CASE WHEN r.summary LIKE '%Pet.visits%' THEN 'pets' ELSE 'orders' END,
       CASE WHEN r.summary LIKE '%Pet.visits%' THEN 'visits' ELSE 'order_items' END,
       CASE WHEN r.summary LIKE '%Pet.visits%' THEN 'pet_id' ELSE 'order_id' END,
       CASE WHEN r.summary LIKE '%Pet.visits%' THEN 20 END,
       CASE WHEN r.summary LIKE '%Pet.visits%'
            THEN 'select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id = any (?) order by v1_0.visit_date' END,
       CASE WHEN r.summary LIKE '%Pet.visits%' THEN NULL ELSE 'association not resolved from the statement; no after-variant generated' END,
       CASE WHEN r.summary LIKE '%Pet.visits%' THEN 'CREATE INDEX qopt_visits_pet_id_idx ON public.visits (pet_id)' END,
       CASE WHEN r.summary LIKE '%Pet.visits%'
            THEN '[{"type":"BATCH_SIZE","target":"Pet.visits","snippet":"@BatchSize(size = 20)"}]'::jsonb
            ELSE '[]'::jsonb END                            -- edge case: no concrete ORM change
  FROM recommendation r WHERE r.kind = 'N_PLUS_ONE_FIX';

INSERT INTO rewrite_recommendation (recommendation_id, rewritten_sql, explanation)
SELECT r.id, 'select o.id,o.created_at,o.total from orders o where o.customer_id=? order by o.created_at desc limit 50',
       'The page shows 50 orders; reading all orders of a customer is not needed.'
  FROM recommendation r WHERE r.kind = 'QUERY_REWRITE';

-- ---------------------------------------------------------------- verifications
-- (1) owners index: finished, verdict IMPROVES, then accepted by the tech lead
-- (2) Pet.visits batch fetching: finished, verdict INCONCLUSIVE (noisy baseline), recommendation stays VERIFIED
-- (3) orders index: failed; (4) orders index again: queued (the only active job of that recommendation)
-- (5) orders N+1 fix: refused, no after-variant
SELECT set_config('qopt.current_user_id', id::text, true) FROM user_account WHERE email = 'Denis.Dev@Example.org';

INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, requested_by_user_id, status, requested_at,
                              started_at, finished_at, order_seed, synthesis_seed, latency_ms, image_digest, batch_form,
                              failure_reason, evidence)
SELECT r.project_id, r.id, s.id, u.id, x.status, x.req, x.st, x.fin, x.n * 1000 + 42, x.n * 1000 + 7, x.lat,
       'sha256:' || encode(sha256(convert_to('postgres:18.0', 'UTF8')), 'hex'), x.bf, x.reason, x.ev::jsonb
  FROM (VALUES
        (1, 'Index on owners(last_name) for prefix search', 'petclinic-2026-11-01.dump', 'Denis.Dev@Example.org', 'RUNNING',
            timestamptz '2026-11-21 11:00:00+00', timestamptz '2026-11-21 11:00:05+00', NULL::timestamptz, 0::numeric, NULL,
            NULL, -- plans as the replay records them (EXPLAIN (FORMAT JSON), ADR 0043)
            '{"serverSettings":{"jit":"off","autovacuum":"off","fsync":"off","shared_buffers":"256MB"},"beforePlans":[{"label":"statement 1","sql":"select o.id, o.first_name, o.last_name from owners o where o.last_name like ?","json":"[\n  {\n    \"Plan\": {\n      \"Node Type\": \"Seq Scan\",\n      \"Parallel Aware\": false,\n      \"Async Capable\": false,\n      \"Relation Name\": \"owners\",\n      \"Alias\": \"o\",\n      \"Startup Cost\": 0.0,\n      \"Total Cost\": 2137.0,\n      \"Plan Rows\": 120,\n      \"Plan Width\": 58,\n      \"Filter\": \"((last_name)::text ~~ ''Dav%''::text)\"\n    }\n  }\n]"}],"afterPlans":[{"label":"statement 1","sql":"select o.id, o.first_name, o.last_name from owners o where o.last_name like ?","json":"[\n  {\n    \"Plan\": {\n      \"Node Type\": \"Index Scan\",\n      \"Parallel Aware\": false,\n      \"Async Capable\": false,\n      \"Scan Direction\": \"Forward\",\n      \"Index Name\": \"owners_last_name_idx\",\n      \"Relation Name\": \"owners\",\n      \"Alias\": \"o\",\n      \"Startup Cost\": 0.42,\n      \"Total Cost\": 12.1,\n      \"Plan Rows\": 120,\n      \"Plan Width\": 58,\n      \"Index Cond\": \"(((last_name)::text ~>=~ ''Dav''::text) AND ((last_name)::text ~<~ ''Daw''::text))\",\n      \"Filter\": \"((last_name)::text ~~ ''Dav%''::text)\"\n    }\n  }\n]"}]}'),
        (2, 'Batch fetching for Pet.visits', 'petclinic-2026-11-01.dump', 'timur.lead@example.org', 'RUNNING',
            timestamptz '2026-11-21 11:30:00+00', timestamptz '2026-11-21 11:30:04+00', NULL, 1.0, 'ANY_ARRAY',
            NULL, '{"serverSettings":{"jit":"off","autovacuum":"off","fsync":"off","shared_buffers":"256MB"}}'),
        (3, 'Index on orders(customer_id, created_at)', 'orders-2026-11-05.dump', 'dina.dba@example.org', 'FAILED',
            timestamptz '2026-11-21 12:00:00+00', timestamptz '2026-11-21 12:00:03+00', timestamptz '2026-11-21 12:02:10+00', 0, NULL,
            'pg_restore failed: snapshot file not found', '{}'),
        (4, 'Index on orders(customer_id, created_at)', 'orders-2026-11-20.dump', 'dina.dba@example.org', 'QUEUED',
            now(), NULL, NULL, 0, NULL, NULL, '{}'),
        (5, 'Fetch order items together with orders', 'orders-2026-11-20.dump', 'Denis.Dev@Example.org', 'REFUSED',
            timestamptz '2026-11-21 12:10:00+00', NULL, NULL, 0, NULL, 'no after-variant for this recommendation', '{}')
       ) AS x(n, summary, snap, email, status, req, st, fin, lat, bf, reason, ev)
  JOIN recommendation r ON r.summary = x.summary
  JOIN database_snapshot s ON s.project_id = r.project_id AND s.file_name = x.snap
  JOIN user_account u ON u.email = x.email;

-- raw runs of (1) and (2): 3 warm-up + 10 measured runs per variant, interleaved
INSERT INTO verification_measurement (verification_run_id, sequence_no, variant, is_warmup, duration_ns, statement_count)
SELECT v.id, g.seq, CASE WHEN g.seq % 2 = 1 THEN 'BEFORE' ELSE 'AFTER' END, g.seq <= 6,
       CASE WHEN r.kind = 'CREATE_INDEX'
            THEN CASE WHEN g.seq % 2 = 1 THEN 92000000 + (g.seq * 7919 % 13) * 900000      -- before: about 92-103 ms
                                         ELSE 11000000 + (g.seq * 7919 % 11) * 150000 END  -- after: about 11-13 ms
            ELSE CASE WHEN g.seq % 2 = 1 THEN 60000000 + (g.seq * 7919 % 17) * 3500000     -- noisy baseline
                                         ELSE 55000000 + (g.seq * 7919 % 13) * 3000000 END END,
       CASE WHEN r.kind = 'CREATE_INDEX' THEN 2 WHEN g.seq % 2 = 1 THEN 61 ELSE 6 END
  FROM verification_run v JOIN recommendation r ON r.id = v.recommendation_id
  CROSS JOIN generate_series(1, 26) AS g(seq)
 WHERE v.status = 'RUNNING';

-- verdicts (synthetic values, not computed by qopt-verdict); storing a verdict finishes the run by trigger
INSERT INTO verification_verdict (verification_run_id, verdict, ratio, ci_lower, ci_upper, welch_df, baseline_cv, harmful,
                                  bootstrap_lower, bootstrap_upper)
SELECT v.id,
       CASE WHEN r.kind = 'CREATE_INDEX' THEN 'IMPROVES' ELSE 'INCONCLUSIVE' END,
       CASE WHEN r.kind = 'CREATE_INDEX' THEN 0.1231 ELSE 0.8890 END,
       CASE WHEN r.kind = 'CREATE_INDEX' THEN 0.1184 ELSE 0.7712 END,
       CASE WHEN r.kind = 'CREATE_INDEX' THEN 0.1280 ELSE 1.0247 END,
       CASE WHEN r.kind = 'CREATE_INDEX' THEN 17.2 ELSE 16.4 END,
       CASE WHEN r.kind = 'CREATE_INDEX' THEN 0.0402 ELSE 0.2511 END,
       false,
       CASE WHEN r.kind = 'CREATE_INDEX' THEN 0.1179 END,
       CASE WHEN r.kind = 'CREATE_INDEX' THEN 0.1286 END
  FROM verification_run v JOIN recommendation r ON r.id = v.recommendation_id
 WHERE v.status = 'RUNNING';

-- the tech lead accepts the verified owners index (allowed transition VERIFIED -> ACCEPTED)
SELECT set_config('qopt.current_user_id', id::text, true) FROM user_account WHERE email = 'timur.lead@example.org';
SET LOCAL qopt.status_reason = 'verdict improves, CI below 1';
UPDATE recommendation SET status = 'ACCEPTED' WHERE summary = 'Index on owners(last_name) for prefix search';
