-- Refresh of the materialized view mv_endpoint_daily_stats without the owner's password (ADR 0017). Only the owner of
-- a materialized view may refresh it, so the function runs with the rights of its owner app_admin (SECURITY DEFINER)
-- and has a fixed search_path. It is not executable by PUBLIC (default privileges of 01_roles.sql); only the worker
-- may call it. The function is copied to docs/database/sql/03_functions_triggers.sql and the grant to 05_grants.sql
-- (LogicScriptsTest).
-- 9. Refresh of the daily endpoint statistics (scheduled job of qopt-worker). The view is created WITH NO DATA, so the
--    first refresh is a plain one; later refreshes are CONCURRENTLY and do not block readers.
CREATE FUNCTION refresh_endpoint_daily_stats() RETURNS void
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp
AS $$
BEGIN
    IF (SELECT c.relispopulated FROM pg_class c WHERE c.oid = 'public.mv_endpoint_daily_stats'::regclass) THEN
        REFRESH MATERIALIZED VIEW CONCURRENTLY mv_endpoint_daily_stats;
    ELSE
        REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats;
    END IF;
END $$;
COMMENT ON FUNCTION refresh_endpoint_daily_stats() IS 'Refreshes mv_endpoint_daily_stats as its owner; executable by svc_worker only';
GRANT EXECUTE ON FUNCTION refresh_endpoint_daily_stats() TO svc_worker;
