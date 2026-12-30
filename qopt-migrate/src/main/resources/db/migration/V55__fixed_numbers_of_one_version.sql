-- ADR 0114: the numbers of a fix that works live come from one version of the application. Until now they were counted
-- from the first start after the change, so a fix that was taken out again before somebody looked was kept with a mix of
-- both versions. Counts those rows again, from the first start to the next one, where that version alone ran fewer
-- queries per request; rows whose traffic is gone stay.
-- Security checklist (docs/database/security.md section 3): no new object and no new right.

UPDATE fix_plan_item i
   SET after_requests = l.requests, after_statements = l.statements, after_executions = l.executions,
       after_duration_ns = l.duration_ns
  FROM fix_plan_item f
  JOIN problem p ON p.id = f.problem_id AND p.type <> 'HELD_CONNECTION'
 CROSS JOIN LATERAL (SELECT min(m.received_at) AS at FROM mapping_report m
                      WHERE m.project_id = f.project_id AND m.received_at > f.code_changed_at) first_start
 CROSS JOIN LATERAL (SELECT min(m.received_at) AS at FROM mapping_report m
                      WHERE m.project_id = f.project_id AND m.received_at > first_start.at) next_start
 CROSS JOIN LATERAL (
        SELECT count(DISTINCT e.request_id) AS requests, count(*) AS statements,
               count(*) FILTER (WHERE t.fingerprint_id = p.fingerprint_id) AS executions,
               coalesce(sum(e.duration_ns) FILTER (WHERE t.fingerprint_id = p.fingerprint_id), 0) AS duration_ns
          FROM statement_event e
          JOIN statement_text t ON t.id = e.statement_text_id
         WHERE e.endpoint_id = p.endpoint_id AND e.request_id IS NOT NULL
           AND e.started_at >= first_start.at AND e.started_at < next_start.at) l
 WHERE i.id = f.id AND f.after_requests > 0 AND next_start.at < f.fixed_at AND l.requests > 0
   AND l.statements * f.after_requests < f.after_statements * l.requests;
