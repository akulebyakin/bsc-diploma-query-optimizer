-- Defect E2E-1 (docs/testing/e2e-petclinic-2026-11-27/README.md section 6; ADR 0033): qopt-worker wrote
-- orm_fix_recommendation.orm_changes as objects {kind, text} with explanatory prose, while the documented format
-- (data dictionary) and qopt-api read {type, target, snippet}; every N+1 suggestion written by the worker failed to
-- load in qopt-api. This migration rewrites such elements into the documented format. The new elements are rebuilt
-- from columns of the same row, exactly as the corrected worker writes them, so nothing is guessed from the prose:
--   type    = kind;
--   target  = association (e.g. 'pets -> visits.pet_id');
--   snippet = '@BatchSize(size = <batch_size>)' | 'spring.jpa.properties.hibernate.default_batch_fetch_size=<batch_size>'
--             | 'left join fetch <parent_table or parent>.<child_table>'; NULL for an unknown kind or a missing
--             batch size (qopt-api then shows no snippet for that element).
-- Elements already in the documented format and the order of the elements are kept. No object is added and no
-- right changes (docs/database/security.md section 3: nothing to grant); the structure is unchanged, so docs/database/sql
-- stays as it is.
UPDATE orm_fix_recommendation o
SET orm_changes = (
    SELECT jsonb_agg(
               CASE
                   WHEN jsonb_typeof(e) = 'object' AND e ? 'kind' AND NOT e ? 'type' THEN
                       jsonb_build_object(
                           'type', e ->> 'kind',
                           'target', o.association,
                           'snippet', CASE e ->> 'kind'
                                          WHEN 'BATCH_SIZE' THEN '@BatchSize(size = ' || o.batch_size || ')'
                                          WHEN 'DEFAULT_BATCH_FETCH_SIZE'
                                              THEN 'spring.jpa.properties.hibernate.default_batch_fetch_size='
                                                   || o.batch_size
                                          WHEN 'JOIN_FETCH'
                                              THEN 'left join fetch ' || coalesce(o.parent_table, 'parent') || '.'
                                                   || o.child_table
                                      END)
                   ELSE e
               END
               ORDER BY t.ord)
    FROM jsonb_array_elements(o.orm_changes) WITH ORDINALITY AS t(e, ord))
WHERE EXISTS (SELECT 1
              FROM jsonb_array_elements(o.orm_changes) AS x(e)
              WHERE jsonb_typeof(x.e) = 'object' AND x.e ? 'kind' AND NOT x.e ? 'type');
