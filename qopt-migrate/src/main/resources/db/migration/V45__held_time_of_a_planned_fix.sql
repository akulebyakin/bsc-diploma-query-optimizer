-- ADR 0098: the fix plan measures a held connection too. Before, such a fix was done as soon as the code was changed.
-- Security checklist (docs/database/security.md section 3): no new object; svc_api inserts whole rows of
-- fix_plan_item and may not update these columns; durations and counts only.

ALTER TABLE fix_plan_item
    ADD COLUMN before_runs           bigint,
    ADD COLUMN before_long_holds     bigint,
    ADD COLUMN before_held_median_ns bigint,
    ADD COLUMN before_held_max_ns    bigint,
    ADD CONSTRAINT fix_plan_item_held_ck CHECK (
        num_nonnulls(before_runs, before_long_holds, before_held_median_ns, before_held_max_ns) IN (0, 4)
        AND before_long_holds BETWEEN 0 AND before_runs
        AND before_held_median_ns BETWEEN 0 AND before_held_max_ns);
COMMENT ON COLUMN fix_plan_item.before_runs IS
    'Only for a held connection (ADR 0098): runs of the endpoint in the 24 hours before the fix was added';
COMMENT ON COLUMN fix_plan_item.before_long_holds IS 'Runs among them that kept a connection for 1 s or longer';
COMMENT ON COLUMN fix_plan_item.before_held_median_ns IS 'Median time these runs kept a connection; 0 = below 0.1 s';
COMMENT ON COLUMN fix_plan_item.before_held_max_ns IS 'Longest time one of these runs kept a connection';

UPDATE fix_plan_item i
   SET before_runs = h.runs, before_long_holds = h.long_holds, before_held_median_ns = h.median_ns,
       before_held_max_ns = h.max_ns
  FROM (SELECT f.id, count(*) AS runs, count(*) FILTER (WHERE r.connection_ns >= 1000000000) AS long_holds,
               percentile_cont(0.5) WITHIN GROUP (ORDER BY coalesce(r.connection_ns, 0))::bigint AS median_ns,
               coalesce(max(r.connection_ns), 0) AS max_ns
          FROM fix_plan_item f
          JOIN problem p ON p.id = f.problem_id AND p.type = 'HELD_CONNECTION'
          JOIN request_event r ON r.endpoint_id = p.endpoint_id
                              AND r.started_at BETWEEN f.added_at - interval '24 hours' AND f.added_at
         GROUP BY f.id) h
 WHERE h.id = i.id;
