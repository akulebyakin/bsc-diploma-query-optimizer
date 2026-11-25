-- Cancelling a queued verification (PATCH /verifications/{id}, ADR 0021) and the project verification list.
-- The status CANCELLED (final, is_active = false) is a row of verification_status added by R__reference_data.sql,
-- which Flyway runs again because its content changed. A job can be cancelled only while it is QUEUED, so it has no
-- started_at and, by the existing CHECK, no finished_at; the time of the cancellation is in audit_log. No CHECK
-- constraint changes.
-- Checklist of docs/database/security.md section 3: no new table, only an index.
-- GET /projects/{projectId}/verifications: newest first per project
CREATE INDEX verification_run_project_requested_idx ON verification_run (project_id, requested_at DESC);
