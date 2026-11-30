-- PLAN.md "Next engineering phase", defect found in project D3 of the PetClinic test (docs/testing/
-- e2e-petclinic-2026-11-27): for a full scan without an index suggestion (a LIKE pattern with a leading wildcard,
-- no usable predicate, an existing index) the worker knew why and stored nothing, so the web interface said "no rule
-- matches this query". The reason of the detection is stored with its evidence; GET /problems/{id} serves it as
-- noSuggestionReason.
-- Security checklist (docs/database/security.md section 3):
--   1. full_scan_evidence stays evidence: svc_worker SELECT, INSERT; no service UPDATE or DELETE (unchanged).
--   2. No personal data: the text names columns, operator classes and index names, never values (bind values are
--      never collected, US1.4).
--   3. No function.
--   4. Table-level grants cover the new column: svc_worker writes it, svc_api reads it.
--   5./6. No new table (DatabasePrivilegesIT unchanged); docs/database/sql and the data dictionary change with this
--      migration.

ALTER TABLE full_scan_evidence ADD COLUMN no_suggestion_reason text CHECK (btrim(no_suggestion_reason) <> '');
COMMENT ON COLUMN full_scan_evidence.no_suggestion_reason IS
    'Why the analysis proposed no index for this scan; NULL when it proposed one';
