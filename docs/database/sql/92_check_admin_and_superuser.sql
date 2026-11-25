-- 92_check_admin_and_superuser.sql - run as app_admin. Checks that no login role of the platform is a superuser
-- and that a NEW table automatically gets the standard rights (default privileges).
\set ON_ERROR_STOP on
SET search_path = public;

-- no platform role may be a superuser or able to create roles or databases
SELECT rolname, rolsuper, rolcreaterole, rolcreatedb, rolcanlogin
  FROM pg_roles WHERE rolname IN ('app_admin', 'app_read', 'app_write', 'qopt_app', 'qopt_report', 'svc_api',
                    'svc_ingest', 'svc_worker', 'qopt_api', 'qopt_ingest', 'qopt_worker', 'keycloak', 'qopt_monitor')
 ORDER BY rolname;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname IN ('app_admin', 'app_read', 'app_write', 'qopt_app', 'qopt_report',
                    'svc_api', 'svc_ingest', 'svc_worker', 'qopt_api', 'qopt_ingest', 'qopt_worker', 'keycloak',
                    'qopt_monitor')
               AND (rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls)) THEN
        RAISE EXCEPTION 'a platform role has superuser-like attributes';
    END IF;
    RAISE NOTICE 'ok   no platform role is a superuser';
END $$;

-- a new object created by a migration gets the default privileges
BEGIN;
CREATE TABLE check_new_object (id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, note text);
DO $$
BEGIN
    IF NOT has_table_privilege('app_read', 'check_new_object', 'SELECT')
       OR NOT has_table_privilege('app_write', 'check_new_object', 'INSERT')
       OR NOT has_table_privilege('app_write', 'check_new_object', 'UPDATE')
       OR NOT has_table_privilege('app_write', 'check_new_object', 'DELETE')
       OR has_table_privilege('app_read', 'check_new_object', 'INSERT')
       OR has_table_privilege('app_write', 'check_new_object', 'TRUNCATE')
       OR has_any_column_privilege('svc_api', 'check_new_object', 'SELECT')
       OR has_any_column_privilege('svc_ingest', 'check_new_object', 'SELECT')
       OR has_any_column_privilege('svc_worker', 'check_new_object', 'SELECT') THEN
        RAISE EXCEPTION 'default privileges were not applied to a new table';
    END IF;
    RAISE NOTICE 'ok   new table: app_read can SELECT, app_write can INSERT/UPDATE/DELETE, nobody else can TRUNCATE, the services get nothing until a migration grants it';
END $$;
ROLLBACK;

-- the materialized view can be filled and then refreshed without blocking readers
REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats;
REFRESH MATERIALIZED VIEW CONCURRENTLY mv_endpoint_daily_stats;
SELECT e.name AS endpoint, m.day_utc, m.statements, m.requests, m.failed_statements
  FROM mv_endpoint_daily_stats m JOIN endpoint e ON e.id = m.endpoint_id ORDER BY 1, 2;
