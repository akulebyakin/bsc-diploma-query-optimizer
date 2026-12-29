-- refresh-demo-dates.sql - moves the observation times of the synthetic demo projects
-- (docs/database/sql/20_test_data.sql) forward, so that their problems are inside the default period of the problem
-- list (24 hours) again. The synthetic set dates its batches, statements, analysis runs and detections on fixed days
-- (2026-11-20 and 2026-11-21); a database loaded with it shows an empty problem list one day later and with every
-- period after 30 days (docs/backend/deployment.md, section 11.10).
--
-- What moves: ingest_batch, statement_event and request_event (with their hourly totals), analysis_run and the detection times of problem, all by the same
-- interval, so that the newest analysis run of the named projects finished one hour ago. Order, durations and gaps
-- stay as they are. Nothing else is changed: users, projects, snapshots, suggestions, verifications, assistant
-- answers and the audit log keep their times, so actions taken by people are never re-dated. Experts cannot create
-- batches or analysis runs, so every moved row belongs to the synthetic set. A row is moved only when it does not end
-- up in the future. The figures stay made up; this changes when they appear, not what they are.
--
-- Run as app_admin, the owner of the tables (the services may not update evidence tables), for example
--   PGUSER=app_admin psql -X -v ON_ERROR_STOP=1 -d qopt -f scripts/demo/refresh-demo-dates.sql
-- Optional: -v projects=petclinic-demo,orders-service (comma-separated names; this is the default). Never name a
-- project with real data. Running it again moves the times forward again; it never moves anything backwards.
\set ON_ERROR_STOP on
\if :{?projects}
\else
\set projects 'petclinic-demo,orders-service'
\endif
SET search_path = public;
BEGIN;
SET LOCAL qopt.status_reason = 'demo dates refreshed';
SELECT set_config('qopt.demo_projects', :'projects', true);

DO $$
DECLARE
    v_names    text[] := string_to_array(current_setting('qopt.demo_projects'), ',');
    v_projects bigint[];
    v_anchor   timestamptz;
    v_delta    interval;
    v_limit    timestamptz := now();
    v_rows     bigint;
BEGIN
    SELECT array_agg(id ORDER BY id) INTO v_projects FROM project WHERE name = ANY (v_names);
    IF v_projects IS NULL OR cardinality(v_projects) <> cardinality(v_names) THEN
        RAISE EXCEPTION 'projects not found: % (found ids %)', v_names, v_projects;
    END IF;

    SELECT max(finished_at) INTO v_anchor FROM analysis_run WHERE project_id = ANY (v_projects);
    IF v_anchor IS NULL THEN
        RAISE EXCEPTION 'the projects % have no analysis run', v_names;
    END IF;
    v_delta := date_trunc('second', v_limit - interval '1 hour' - v_anchor);
    IF v_delta <= interval '0' THEN
        RAISE NOTICE 'nothing to do: the newest analysis run finished at %', v_anchor;
        RETURN;
    END IF;
    RAISE NOTICE 'projects %: moving times forward by %', v_names, v_delta;

    UPDATE ingest_batch SET sent_at = sent_at + v_delta, received_at = received_at + v_delta
     WHERE project_id = ANY (v_projects) AND greatest(sent_at, received_at) + v_delta <= v_limit;
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    RAISE NOTICE 'ingest_batch: % rows', v_rows;

    UPDATE statement_event SET started_at = started_at + v_delta
     WHERE project_id = ANY (v_projects) AND started_at + v_delta <= v_limit;
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    RAISE NOTICE 'statement_event: % rows', v_rows;

    UPDATE request_event SET started_at = started_at + v_delta
     WHERE project_id = ANY (v_projects) AND started_at + v_delta <= v_limit;
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    RAISE NOTICE 'request_event: % rows', v_rows;
    PERFORM rebuild_endpoint_hourly(id) FROM unnest(v_projects) AS id;
    PERFORM rebuild_query_hourly(id) FROM unnest(v_projects) AS id;

    UPDATE analysis_run SET started_at = started_at + v_delta, finished_at = finished_at + v_delta
     WHERE project_id = ANY (v_projects) AND finished_at + v_delta <= v_limit;
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    RAISE NOTICE 'analysis_run: % rows', v_rows;

    UPDATE problem SET first_detected_at = first_detected_at + v_delta, last_detected_at = last_detected_at + v_delta
     WHERE project_id = ANY (v_projects) AND last_detected_at + v_delta <= v_limit;
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    RAISE NOTICE 'problem: % rows', v_rows;
END $$;

-- the daily endpoint load is read from the materialized view; rebuild it from the moved statements
SELECT refresh_endpoint_daily_stats();

SELECT p.name AS project, count(*) FILTER (WHERE v.status = 'OPEN') AS open_problems,
       count(*) FILTER (WHERE v.status = 'OPEN' AND v.last_detected_at >= now() - interval '24 hours') AS open_last_24h,
       max(v.last_detected_at) AS last_detected_at
  FROM project p JOIN v_problem_list v ON v.project_id = p.id
 WHERE p.name = ANY (string_to_array(current_setting('qopt.demo_projects'), ','))
 GROUP BY p.name ORDER BY p.name;
COMMIT;
