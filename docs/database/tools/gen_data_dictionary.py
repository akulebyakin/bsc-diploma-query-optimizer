#!/usr/bin/env python3
"""Generates ../data-dictionary.md from a database built by ../run_all.sh plus the descriptions below.
Types, nullability, defaults, keys and constraints are read from the PostgreSQL catalog, so the dictionary cannot
drift from the DDL. Usage: PGHOST=... PGPORT=... PGUSER=app_admin PGPASSWORD=... python3 gen_data_dictionary.py"""
import json, os, subprocess, sys

BLOCKS = [
    ("1. Reference tables", "Fixed lists of codes. Filled by `sql/10_reference_data.sql`, changed only by migrations; the application can only read them.",
     ["role", "problem_type", "problem_status", "recommendation_kind", "recommendation_status",
      "recommendation_status_transition", "verification_status", "verdict"]),
    ("2. Users and access", "Platform users, their roles (US7.2) and the keys of their AI agents (ADR 0063). Holds personal data.", ["user_account", "user_role", "agent_key"]),
    ("3. Projects and snapshots", "Connected applications, their members and the database snapshots registered for them (US7.1, ADR 0005, ADR 0073).",
     ["project", "project_member", "collector_contact", "database_snapshot"]),
    ("4. Collected workload", "SQL statements reported by the collector (US1.1, US1.2, US1.4). No bind values are ever stored.",
     ["ingest_batch", "endpoint", "code_location", "query_fingerprint", "statement_text", "statement_event",
      "request_event", "endpoint_hourly", "query_hourly", "kafka_lag", "mapping_report", "version_test"]),
    ("5. Analysis and problems", "Analysis runs and the problems they detect (US2.1-US2.4, US5.1).",
     ["analysis_run", "problem", "problem_detection", "n_plus_one_evidence", "full_scan_evidence", "problem_fact",
      "problem_trace_measure"]),
    ("6. Recommendations", "Proposed changes for a problem and their life cycle (US3.1-US3.4, US5.2).",
     ["recommendation", "index_recommendation", "orm_fix_recommendation", "rewrite_recommendation", "batch_write_recommendation",
      "recommendation_problem", "recommendation_status_history", "fix_plan_item", "fix_pull_request", "fix_pull_request_item", "assistant_answer", "assistant_recommendation"]),
    ("7. Verification by replay", "Replay jobs, raw run times and the statistical verdict (US4.1, US4.2, US5.2, ADR 0005, ADR 0006).",
     ["scenario_version", "verification_run", "verification_measurement", "verification_verdict"]),
    ("8. Audit", "Who changed what (no values, no personal data).", ["audit_log"]),
    ("9. Platform settings", "Settings changed in the web interface instead of in the deployment's environment.",
     ["assistant_model_setting", "github_app", "repository_connection"]),
]

TABLES = {
 "role": ("User role. Codes: DEVELOPER, TECH_LEAD, DBA, ADMINISTRATOR.", "Exactly the 4 codes of the backlog (US7.2); code in upper case."),
 "problem_type": ("Kind of detected problem; one row per detector.", "Every detector of the platform has a row before it stores problems."),
 "problem_status": ("State of a problem: OPEN, NOT_DETECTED or WONT_FIX.", "Fixed list."),
 "recommendation_kind": ("Kind of recommendation: CREATE_INDEX, N_PLUS_ONE_FIX, QUERY_REWRITE.", "Each kind has exactly one detail table."),
 "recommendation_status": ("State of a recommendation: UNVERIFIED, VERIFIED, ACCEPTED, REJECTED.", "is_final is true only for decisions of a tech lead."),
 "recommendation_status_transition": ("Allowed status changes; read by the trigger on recommendation.", "No transition to the same status; ACCEPTED is reachable only from VERIFIED."),
 "verification_status": ("State of a verification job: QUEUED, RUNNING, DONE, FAILED, REFUSED, CANCELLED.", "is_active is true exactly for QUEUED and RUNNING; CANCELLED (V17) only from QUEUED, so a cancelled job has neither started_at nor finished_at."),
 "verdict": ("Outcome of a verification: IMPROVES, NEUTRAL, DEGRADES, INCONCLUSIVE (ADR 0006).", "Fixed list."),
 "user_account": ("A person who signs in to the platform.", "E-mail unique without regard to letter case and in a valid form; full name not blank; password, if present, only as a bcrypt or Argon2id hash (NULL for accounts that sign in through Keycloak, ADR 0019); idp_subject unique; updated_at and last_login_at not before created_at. Inactive users are kept (is_active = false), not deleted, so that history keeps its references."),
 "user_role": ("Many-to-many link: which roles a user has.", "No duplicates (primary key); deleted together with the user."),
 "collector_contact": ("Last contact of the collector of a project and requests with its replaced key (ADR 0060); the API derives the connection state (Live, Idle, No data, Wrong key, Not connected) from it.", "One row per project, created by the first batch or the first key replacement; the last batch with statements is never after the last contact; the replaced key only as its SHA-256 digest, hidden from app_read."),
 "agent_key": ("Personal key with which an AI agent (Claude Code, Cursor, ...) reads one project through the MCP endpoint of qopt-api and, with scope VERIFY, starts verifications (ADR 0063).", "One user and one project; name not blank; scope READ or VERIFY; digest exactly 32 bytes and unique, the plain key is never stored, only its last 4 characters; expires after creation; revoked, never deleted. Written by qopt-api only; app_read sees every column except the digest."),
 "fix_plan_item": ("Fixes the team chose for the next change of the code, one plan per project (ADR 0091): a suggestion, or a problem that has only advice; with the load of the endpoint before the change.", "One row per suggestion and one per problem without a suggestion (unique); counts are not negative; a user of the change only together with its time."),
 "fix_pull_request": ("Changes of the code started with \"Create pull request\" in the fix plan (ADR 0092): the workflow run in GitHub Actions, then the pull request and its state.", "At most one unfinished row per project (partial unique index); a failure only with status FAILED; an end only with a final status; a number for every status after RUNNING except FAILED."),
 "fix_pull_request_item": ("Fixes of the plan that a pull request puts into the code (ADR 0092).", "One row per pull request and fix (primary key)."),
 "repository_connection": ("The GitHub repository of a project, reached through the GitHub App (ADR 0102) or with a token of the person who connected it (ADR 0092).", "One row per project; repository has the form owner/name; either an installation of the App or a token, the token only as AES-256-GCM ciphertext whose key is in the environment of qopt-api, never in the database. Read and written by qopt-api only; app_read sees every column except the token."),
 "github_app": ("The GitHub App of the platform, created by an administrator (ADR 0102).", "One row at most; client secret and private key only as AES-256-GCM ciphertext whose key is in the environment of qopt-api, never in the database. Read and written by qopt-api only; app_read sees every column except these two."),
 "project_member": ("Many-to-many link: which users may open a project besides its owner (project.created_by_user_id) and administrators (ADR 0073).", "No duplicates (primary key); deleted together with the project or the user."),
 "project": ("A connected application whose SQL is collected; owns all collected and derived data.", "Name unique without regard to letter case and not blank; token digest exactly 32 bytes and unique; the plain token is never stored, only its last 4 characters for recognition."),
 "database_snapshot": ("A pg_dump file of the target database, registered for execution plans and replay.", "The same file (by SHA-256) is registered once per project among the copies that are not deleted; an uploaded file has a stored_name, a file of the server folder has none; size positive; server version like 18 or 18.1."),
 "problem_trace_measure": ("Trace of a problem's endpoint in one analysis window (ADR 0065): the run that found the problem and a later run compare before and after a fix.", "Append-only; counts only; one row per problem and run when the endpoint had requests in the window."),
 "batch_write_recommendation": ("Batch writes proposal of a WRITE_ONE_BY_ONE problem (ADR 0066): the verification writes batch_rows rows one by one and as one JDBC batch on the database copy, every run rolled back.", "One-to-one with recommendation; kind BATCH_WRITE (checked by a trigger)."),
 "request_event": ("One HTTP request or run of background work (ADR 0086) with its total time and its time in the database, reported by the collector (ADR 0076); also requests without SQL.", "One row per request id and project; duration NULL when the collector did not measure it (before ADR 0076); no URL, parameter or user."),
 "endpoint_hourly": ("Totals of request_event per UTC hour, endpoint, source and duration bucket (ADR 0076), from which the Live page reads long periods and percentiles.", "Written in the transaction that stores the requests, so it always equals the sum of request_event; rebuild_endpoint_hourly(project) computes it again. Bucket -1 holds the requests without a measured time and only it has no minimum and maximum."),
 "query_hourly": ("Totals of statement_event per UTC hour, query, endpoint, place in the code, source and duration bucket (ADR 0112), from which the Live page reads the figures per query.", "Written in the transaction that stores the statements, so it always equals the sum of statement_event; rebuild_query_hourly(project) computes it again."),
 "kafka_lag": ("Messages of a Kafka topic that a consumer group of the application has not read yet (ADR 0113), shown on the Live page.", "Last reading only, replaced in place; the API ignores a reading older than 3 minutes. Of several instances the last one counts."),
 "mapping_report": ("JPA mapping and selected Hibernate settings of the application, sent by the collector once after start (ADR 0064); the worker reads the newest per project.", "Append-only; report is a JSON object (qopt-protocol MappingReport) with names and the six settings of MappingReport.SETTINGS only."),
 "version_test": ("One scenario that two versions of an application ran under equal conditions, sent by `qopt-compare` (ADR 0093); the page Versions shows the newest per scenario.", "Append-only; a repeated test adds a row. report is a JSON object (qopt-protocol VersionTestReport) without any result or value."),
 "ingest_batch": ("One request of the collector with a batch of statements.", "statement_count equals the number of statement_event rows of the batch; dropped_events not negative; sent_at is the collector clock, received_at the platform clock."),
 "endpoint": ("HTTP method and route of the application, e.g. GET /owners/{id}, or background work, e.g. JOB InvoiceJob.send (ADR 0086).", "Unique per project; route templates, not concrete URLs (no ids or personal data in the name)."),
 "code_location": ("First application frame in the call stack (class, method, line).", "Unique per project; line -1 when the class has no line information."),
 "query_fingerprint": ("Group of statements that differ only in literals and IN-list length.", "fingerprint = SHA-256 (hex, lower case) of fingerprint_sql; unique per project."),
 "statement_text": ("A distinct normalized SQL text, stored once.", "sql_sha256 = SHA-256 of normalized_sql; unique per project; bind values are always '?'."),
 "statement_event": ("One executed SQL statement.", "Belongs to the same project as its batch, text, endpoint and code location (composite foreign keys); duration not negative; params is a JSON array of parameter shapes and never contains values (US1.4); batch_size at least 1."),
 "analysis_run": ("One run of the detectors over the collected statements of a project.", "finished_at not before started_at; SKIPPED full-scan step has no explained plans; the snapshot belongs to the same project."),
 "problem": ("A detected inefficiency; keeps its id across runs so that recommendations and verifications keep their reference.", "problem_key unique per project; type never changes; fingerprint, endpoint and code location of the same project; last_detected_at not before first_detected_at."),
 "problem_detection": ("Many-to-many link between problems and the runs that found them, with the measured load in that run.", "One row per problem and run; calls at least 1; share of endpoint time between 0 and 1, and the shares of one endpoint in one run do not add up to more than 1 (checked by the analysis, see design.md)."),
 "n_plus_one_evidence": ("Details of an N+1 detection; one-to-one with problem_detection.", "Only for problems of type N_PLUS_ONE (trigger); repeat_max at least 2 and not below the median."),
 "full_scan_evidence": ("Details of a full table scan detection; one-to-one with problem_detection.", "Only for problems of type FULL_SCAN (trigger); row estimates not negative."),
 "problem_fact": ("Evidence of a detection by a check of the catalog (ADR 0050, docs/checks/README.md): named facts in display order; many per problem_detection.", "Positions start at 1; a name appears once per detection; written by the worker for the types of the catalog, not for N_PLUS_ONE and FULL_SCAN; append-only."),
 "recommendation": ("A proposed change; problem_id is its primary problem, whose statement verification replays. A CREATE_INDEX recommendation can address further problems through recommendation_problem (ADR 0034).", "recommendation_key unique per project (for CREATE_INDEX the SHA-256 of kind and DDL only, so one row per index and project); same project as the problem; merged_into_id, set only by V20, points from a merged duplicate to its survivor in the same project; kind never changes; status changes only along recommendation_status_transition; VERIFIED only with a finished verification (trigger). ASSISTANT proposals are labeled generated and unverified (US3.4)."),
 "index_recommendation": ("CREATE INDEX proposal; one-to-one with recommendation.", "Only for kind CREATE_INDEX (trigger); the DDL starts with CREATE INDEX or CREATE UNIQUE INDEX."),
 "orm_fix_recommendation": ("Fix for an N+1 problem; one-to-one with recommendation.", "Only for kind N_PLUS_ONE_FIX (trigger); either an after-variant or a note why none exists; orm_changes is a JSON array of objects with type (BATCH_SIZE, DEFAULT_BATCH_FETCH_SIZE or JOIN_FETCH), target and snippet, written by qopt-worker and read by qopt-api through one shared record (ADR 0033); the snippet is code that can be pasted, never prose. V19 converted the elements {kind, text} that the worker wrote before (defect E2E-1)."),
 "rewrite_recommendation": ("Query rewrite proposal; one-to-one with recommendation.", "Only for kind QUERY_REWRITE (trigger); rewritten SQL not blank."),
 "assistant_answer": ("Answer of the AI assistant for one problem (ADR 0027): who answered (provider, model), the SHA-256 of the prompt, token counts, the raw answer and whether it was used.", "Problem of the same project; prompt_sha256 is 64 hex characters; outcome is USED, NO_ANSWER, INVALID or UNSAFE; written by qopt-worker, never updated or deleted. The prompt itself is not stored, only its hash."),
 "assistant_model_setting": ("Provider, model, encrypted key and prices of one model of the query tuning assistant, chosen by an administrator in the web interface (ADR 0054); one row per slot (PRIMARY, FALLBACK). Without a PRIMARY row the environment of qopt-api (QOPT_ASSISTANT_*) decides.", "Slot PRIMARY or FALLBACK; provider from a fixed list; base URL starts with http:// or https://; key and its hint both present or both NULL; the key only as AES-256-GCM ciphertext whose key is in the environment of qopt-api, never in the database; prices not negative. Read and written by qopt-api only; app_read sees every column except the key."),
 "assistant_recommendation": ("Recommendation that an assistant answer produced (ADR 0027).", "Answer and recommendation of the same project; one row per pair; written by qopt-worker, never updated or deleted."),
 "recommendation_problem": ("Further problem that one recommendation addresses besides its primary problem: the same index for several statement forms or endpoints (ADR 0034).", "Recommendation and problem of the same project; one row per pair; added by qopt-worker, never updated or deleted."),
 "recommendation_status_history": ("Append-only history of status changes.", "Written only by the trigger; the application cannot change or delete rows; old and new status differ."),
 "scenario_version": ("Stored version of the verification scenario of one suggestion (ADR 0026, ADR 0042): a JSON document of schema version 1 that a verification can run instead of the defaults.", "Suggestion of the same project; versions numbered from 1 per suggestion; the document is a JSON object and document_sha256 the SHA-256 of the text the API validated; inserted by qopt-api, never updated or deleted (an edit is a new version). The API stores only documents that pass the scenario schema and whose change equals the suggestion's."),
 "verification_run": ("One replay job for one recommendation on one snapshot.", "At most one QUEUED or RUNNING job per recommendation (partial unique index); a QUEUED job can be CANCELLED (V17); at least 10 measured repetitions (US4.2); the times are in order; FAILED and REFUSED have a reason; DONE and FAILED have finished_at; recommendation and snapshot of the same project."),
 "verification_measurement": ("Raw time of one replay run (warm-up or measured).", "Position unique per job; duration positive; added only while the job is RUNNING; never updated."),
 "verification_verdict": ("Statistical result of a finished job; one-to-one with verification_run.", "Stored only for a RUNNING job, which it then finishes (trigger); the ratio lies inside its confidence interval; bootstrap bounds both present or both absent; never updated."),
 "audit_log": ("Append-only log of changes to users, roles, projects, snapshots, recommendations and verifications.", "Written only by the trigger; holds column names, never values, so it contains no personal data."),
}

COLS = {
 "code": "Code (natural primary key), upper case", "name": "Display name", "description": "Explanation shown in the user interface",
 "is_final": "True if no further automatic change is expected", "is_active": "True if active",
 "from_status": "Status before the change", "to_status": "Status after the change",
 "id": "Surrogate primary key (identity)", "project_id": "Owning project",
 "email": "E-mail address, used as login name (personal data, masked for app_read)",
 "full_name": "Full name (personal data, masked for app_read)",
 "password_hash": "bcrypt or Argon2id hash with salt; optional Spring Security prefix {bcrypt} or {argon2}; NULL for accounts that sign in through Keycloak (V16); never readable by the services",
 "idp_subject": "Subject (sub claim) of the linked Keycloak user (V16); NULL until the first sign-in through Keycloak; not readable by app_read",
 "created_at": "When the row was created", "updated_at": "When the row was last changed (set by trigger)",
 "last_login_at": "Last successful sign-in", "user_id": "User", "role_code": "Role",
 "granted_at": "When the role was granted", "granted_by_user_id": "Administrator who granted the role",
 "token_sha256": "SHA-256 digest of the ingest token (the token itself is shown once and not stored)",
 "token_hint": "Last 4 characters of the current access key, shown masked; NULL for keys created before V13",
 "token_created_at": "When the current access key was created",
 "created_by_user_id": "User who registered the project", "file_name": "File name of the dump",
 "stored_name": "Name of an uploaded file in the upload folder; NULL = a file of the server folder (ADR 0078)", "file_deleted_at": "When the copy was deleted; the row stays for the results of its verifications",
 "file_sha256": "SHA-256 of the dump file (evidence of which data were used)", "size_bytes": "Size of the dump file",
 "server_version": "PostgreSQL major or major.minor version of the dump", "registered_at": "When it was registered",
 "registered_by_user_id": "User (usually DBA) who registered it", "received_at": "When the platform received the batch",
 "sent_at": "When the collector sent the batch (application clock)", "protocol_version": "Version of the collector contract (qopt-protocol)",
 "app_name": "Application name reported by the collector", "collector_version": "Collector version",
 "dropped_events": "Statements dropped by the collector because its queue was full", "statement_count": "Number of statements in the batch",
 "class_name": "Fully qualified Java class", "method_name": "Java method", "line_number": "Source line, -1 if unknown",
 "fingerprint": "SHA-256 (hex) of fingerprint_sql", "fingerprint_sql": "Normalized text of the group: literals removed, IN lists collapsed",
 "first_seen_at": "When the fingerprint was first seen", "sql_sha256": "SHA-256 (hex) of normalized_sql",
 "normalized_sql": "SQL text with every bind value replaced by ?", "fingerprint_id": "Fingerprint group",
 "batch_id": "Batch that delivered the statement", "statement_text_id": "Normalized SQL text",
 "endpoint_id": "HTTP endpoint; NULL outside an HTTP request", "code_location_id": "Code location; NULL if no application frame",
 "request_id": "Identifier of the HTTP request (groups statements for N+1 detection); NULL outside a request",
 "started_at": "Start time", "duration_ns": "Execution time in nanoseconds",
 "params": "JSON array of parameter shapes (type, length bucket, prefix pattern), never values",
 "rows_read": "Result rows the application read; NULL when the collector did not count them (ADR 0086)",
 "rows_repeated": "How many of rows_read the previous run of the same job or activity read as well; an estimate above 128 rows, NULL if not compared (ADR 0087)",
 "transaction_no": "Number of the transaction within the request or run; NULL with auto-commit, outside a request or from an older collector (ADR 0105)",
 "batch_size": "Rows in a JDBC batch (1 = single statement); for N+1 fixes: proposed batch fetch size",
 "success": "False if the statement raised an error", "snapshot_id": "Snapshot whose copy was used",
 "started_by_user_id": "User who started the run; NULL = scheduled", "finished_at": "End time",
 "statements": "Statements analyzed", "requests": "Requests analyzed",
 "n_plus_one_threshold": "Repeats per request that count as N+1 (default 10, US2.1)",
 "full_scan_row_threshold": "Estimated table rows above which a sequential scan is flagged (US2.2)",
 "full_scan_status": "DONE, PARTIAL (stopped at a time or count limit) or SKIPPED (no snapshot copy)",
 "full_scan_note": "Why the full-scan step was partial or skipped", "plans_explained": "Execution plans obtained",
 "plans_failed": "Statements whose plan could not be obtained",
 "problem_key": "SHA-256 of type, fingerprint, endpoint and scanned table: identity across runs",
 "type": "Problem type (reference)", "status": "Current status (reference)",
 "first_detected_at": "First detection", "last_detected_at": "Latest detection", "problem_id": "Problem",
 "analysis_run_id": "Analysis run", "calls": "Executions in the analyzed window",
 "total_duration_ns": "Sum of execution times in nanoseconds", "share_of_endpoint_time": "Share of the endpoint's database time, 0..1 (US2.4); NULL = not measured",
 "parent_fingerprint_id": "Statement that precedes the repeated statements; NULL if not found",
 "repeat_max": "Largest number of repeats in one request", "repeat_median": "Median number of repeats per affected request",
 "affected_requests": "Requests that showed the pattern", "table_schema": "Schema of the table", "table_name": "Table",
 "table_rows": "Planner estimate of table rows", "plan_rows": "Planner estimate of rows returned",
 "scan_filter": "Filter condition of the sequential scan from the plan",
 "no_suggestion_reason": "Why the analysis proposed no index for this scan; NULL when it proposed one",
 "recommendation_key": "SHA-256 identity across runs: of kind and DDL for CREATE_INDEX (ADR 0034), of problem key, kind and change otherwise",
 "merged_into_id": "Survivor this duplicate index recommendation was merged into by V20; NULL for a current recommendation",
 "linked_at": "When the analysis first linked the problem",
 "kind": "Recommendation kind (reference)", "origin": "DETECTOR (rule-based) or ASSISTANT (generated, US3.4)",
 "summary": "One-line description", "before_sql": "Statement replayed on the before side",
 "recommendation_id": "Recommendation", "index_ddl": "CREATE INDEX statement to apply on the snapshot copy",
 "association": "Association of the fix; qopt-worker names it by table and foreign key, e.g. pets -> visits.pet_id (? for an unknown parent table), because entity names are not visible in SQL; the demo data use the entity form, e.g. Pet.visits; NULL if not resolved", "parent_table": "Table of the parent entity; NULL if not resolved (no catalog foreign key on the analysis copy and no parent statement)",
 "child_table": "Table of the repeated statement", "fk_column": "Foreign key column of the child table",
 "after_sql_template": "SQL the proposed ORM change would emit (after side of the replay)",
 "after_sql_note": "Why no after-variant was generated", "supporting_index_ddl": "Index on the foreign key if none exists",
 "orm_changes": "JSON array of proposed ORM changes: objects {type, target, snippet}; target as in association; snippet only code, e.g. @BatchSize(size = 32), spring.jpa.properties.hibernate.default_batch_fetch_size=32 or left join fetch pets.visits (qopt-api shows it as the change and the diff)",
 "rewritten_sql": "Proposed SQL", "explanation": "Why the rewrite helps",
 "old_status": "Status before; NULL for the first row", "new_status": "Status after", "changed_at": "When",
 "changed_by_user_id": "User from the session setting qopt.current_user_id; NULL = system", "reason": "Optional reason (session setting qopt.status_reason)",
 "requested_by_user_id": "User who started the verification", "requested_at": "When the job was requested",
 "repetitions": "Measured runs per variant (at least 10)", "warmup_runs": "Discarded runs per variant",
 "order_seed": "Seed of the randomized interleaved order", "synthesis_seed": "Seed of parameter synthesis",
 "latency_ms": "Added per-statement latency in milliseconds (model of network cost)",
 "cpu_limit": "CPU limit of the snapshot container", "memory_limit_mb": "Memory limit of the snapshot container in MB",
 "image_digest": "Digest of the pinned PostgreSQL image", "batch_form": "Form of the N+1 after-variant: ANY_ARRAY or IN_LIST",
 "failure_reason": "Error or precondition that stopped the job",
 "evidence": "JSON object with the rest of the replay evidence: serverSettings, statements (sql, bindings, notes, valuesDigest), workload statistics",
 "verification_run_id": "Verification job", "sequence_no": "Position in the interleaved order", "variant": "BEFORE or AFTER",
 "is_warmup": "True for discarded warm-up runs", "statement_count": "Statements (round trips) in the run",
 "verdict": "Verdict (reference)", "ratio": "Geometric mean time after / before", "ci_lower": "Lower bound of the 95% confidence interval of the ratio",
 "ci_upper": "Upper bound of the 95% confidence interval of the ratio", "welch_df": "Degrees of freedom of the Welch interval",
 "baseline_cv": "Coefficient of variation of the before runs", "harmful": "True if the change makes the workload slower beyond the margin",
 "bootstrap_lower": "Lower bound of the bootstrap check interval", "bootstrap_upper": "Upper bound of the bootstrap check interval",
 "computed_at": "When the verdict was computed", "occurred_at": "When the change happened",
 "actor_user_id": "Platform user from the session setting; NULL = system job", "db_role": "Database role that made the change",
 "transaction_id": "Database transaction id (groups changes of one transaction)", "action": "INSERT, UPDATE or DELETE",
 "row_pk": "Primary key of the changed row as text", "changed_columns": "Names of changed columns (UPDATE only)",
}
# table-specific overrides
COLS_T = {
 ("collector_contact", "project_id"): "Project whose collector this is",
 ("collector_contact", "last_seen_at"): "Last accepted batch, including an empty heartbeat batch; NULL before the first",
 ("collector_contact", "last_data_at"): "Last accepted batch with at least one statement; NULL before the first",
 ("collector_contact", "previous_token_sha256"): "SHA-256 of the key replaced last; requests with it are refused and counted",
 ("collector_contact", "previous_token_hint"): "Last four characters of the replaced key, shown with the Wrong key state",
 ("collector_contact", "last_rejected_at"): "Last request with the replaced key",
 ("collector_contact", "rejected_count"): "Requests with the replaced key since the last accepted batch",
 ("fix_plan_item", "id"): "Identifier of the planned fix",
 ("fix_plan_item", "problem_id"): "Problem it fixes; the primary one of a suggestion",
 ("fix_pull_request", "id"): "Identifier",
 ("fix_pull_request", "project_id"): "Project whose plan it changes",
 ("fix_pull_request", "repository"): "Repository at the start, owner/name",
 ("fix_pull_request", "base_branch"): "Branch the pull request goes into",
 ("fix_pull_request", "branch"): "New branch with the change; NULL until the run has started",
 ("fix_pull_request", "status"): "RUNNING (Claude Code works), OPEN, MERGED, CLOSED or FAILED",
 ("fix_pull_request", "failure"): "NO_ACCESS, WORKFLOW_MISSING, RUN_FAILED, NOT_OPENED or GITHUB_UNAVAILABLE; only with FAILED",
 ("fix_pull_request", "checks"): "Workflow runs of its newest commit: NONE, RUNNING, PASSED or FAILED",
 ("fix_pull_request", "run_id"): "Workflow run in GitHub Actions",
 ("fix_pull_request", "number"): "Number of the pull request; NULL before it is open",
 ("fix_pull_request", "url"): "The pull request, or the workflow run before there is one",
 ("fix_pull_request", "started_at"): "When it was started",
 ("fix_pull_request", "started_by_user_id"): "User who started it; NULL if removed",
 ("fix_pull_request", "looked_at"): "When qopt last asked GitHub",
 ("fix_pull_request", "finished_at"): "When it was merged, closed or failed; NULL before",
 ("fix_pull_request_item", "pull_request_id"): "The pull request",
 ("fix_pull_request_item", "fix_plan_item_id"): "The planned fix",
 ("repository_connection", "project_id"): "The project",
 ("repository_connection", "repository"): "owner/name on GitHub",
 ("repository_connection", "base_branch"): "Default branch; pull requests go into it",
 ("repository_connection", "token_encrypted"): "GitHub token: 12-byte nonce, then AES-256-GCM ciphertext and tag; NULL with the App",
 ("repository_connection", "workflow_found"): "The default branch had qopt-fix.yml at the last look",
 ("repository_connection", "installation_id"): "Installation of the GitHub App; NULL with a token",
 ("repository_connection", "workflow_pull_number"): "Open pull request that adds or changes the workflow; NULL without one",
 ("repository_connection", "workflow_pull_url"): "Address of that pull request",
 ("github_app", "id"): "Always 1",
 ("github_app", "app_id"): "Number of the App on GitHub",
 ("github_app", "slug"): "Name of the App in the addresses of GitHub",
 ("github_app", "client_id"): "Public identifier for the sign-in at GitHub",
 ("github_app", "client_secret_encrypted"): "Client secret: 12-byte nonce, then AES-256-GCM ciphertext and tag",
 ("github_app", "private_key_encrypted"): "Private key, encrypted in the same way",
 ("github_app", "created_at"): "When it was created",
 ("github_app", "created_by_user_id"): "Administrator who created it; NULL if removed",
 ("repository_connection", "connected_at"): "When it was connected",
 ("repository_connection", "connected_by_user_id"): "User who connected it; NULL if removed",
 ("fix_plan_item", "recommendation_id"): "The planned suggestion; NULL for a problem with only advice",
 ("fix_plan_item", "project_id"): "Project of the plan",
 ("fix_plan_item", "added_at"): "When it was added to the plan",
 ("fix_plan_item", "added_by_user_id"): "User who added it; NULL if removed",
 ("fix_plan_item", "before_requests"): "Requests of the problem's endpoint in the 24 hours of traffic before it was added",
 ("fix_plan_item", "before_statements"): "All statements of these requests; a batch counts once",
 ("fix_plan_item", "before_executions"): "Executions of the problem's statement in these requests",
 ("fix_plan_item", "before_duration_ns"): "Database time of the problem's statement in these requests",
 ("fix_plan_item", "code_changed_at"): "When a person or an agent said that the code was changed; NULL before",
 ("fix_plan_item", "code_changed_by_user_id"): "User who said it; NULL before or if removed",
 ("project_member", "project_id"): "The project the user may open",
 ("project_member", "user_id"): "The member",
 ("project_member", "added_at"): "When the member was added",
 ("project_member", "added_by_user_id"): "User who added the member; NULL if added by a migration or removed",
 ("agent_key", "user_id"): "Owner of the key; the agent acts with this user's roles",
 ("agent_key", "project_id"): "The only project the key can read",
 ("agent_key", "name"): "Label the user gave the key, e.g. the agent or the machine",
 ("agent_key", "scope"): "READ (problems, suggestions, results) or VERIFY (also start and cancel own verifications)",
 ("agent_key", "key_sha256"): "SHA-256 digest of the key (the key itself is shown once and not stored)",
 ("agent_key", "key_hint"): "Last 4 characters of the key, shown masked",
 ("agent_key", "created_at"): "When the key was created",
 ("agent_key", "expires_at"): "After this the key is refused (90 days after creation)",
 ("agent_key", "last_used_at"): "Last accepted request, updated at most once a minute; NULL if never used",
 ("agent_key", "revoked_at"): "When the owner revoked the key; NULL while it works",
 ("assistant_model_setting", "slot"): "PRIMARY (asked first) or FALLBACK (asked when the primary fails after its retry)",
 ("assistant_model_setting", "provider"): "OPENAI, GEMINI, ANTHROPIC, OPENROUTER or CUSTOM; picks the default base URL in the interface",
 ("assistant_model_setting", "base_url"): "OpenAI-compatible base URL without /chat/completions",
 ("assistant_model_setting", "model"): "Model id as the provider names it",
 ("assistant_model_setting", "api_key_encrypted"): "Key of the provider: 12-byte nonce, then AES-256-GCM ciphertext and tag; NULL for a server without a key",
 ("assistant_model_setting", "api_key_hint"): "Last four characters of the key, shown to administrators; NULL without a key",
 ("assistant_model_setting", "reasoning_effort"): "reasoning_effort sent with each request; NULL = not sent",
 ("assistant_model_setting", "input_usd_per_million"): "Price of a million input tokens in US dollars, for the cost meter; 0 when unknown",
 ("assistant_model_setting", "output_usd_per_million"): "Price of a million output tokens in US dollars",
 ("assistant_model_setting", "updated_by_user_id"): "Administrator who saved the row; NULL after the user was deleted",
 ("assistant_model_setting", "updated_at"): "When the row was saved",
 ("problem_fact", "position"): "Display order of the fact, from 1",
 ("problem_fact", "name"): "Stable key of the fact, e.g. repeats_max",
 ("problem_fact", "label"): "English label shown in the interface",
 ("problem_fact", "value"): "Value formatted by the worker (counts, names, shortened SQL with placeholders, advice)",
 ("problem_fact", "unit"): "Unit of the value; NULL without one",
 ("statement_event", "batch_size"): "Rows in a JDBC batch (1 = single statement)",
 ("orm_fix_recommendation", "batch_size"): "Proposed batch fetch size (@BatchSize); NULL for a fetch join",
 ("ingest_batch", "statement_count"): "Number of statements in the batch",
 ("problem_trace_measure", "requests"): "Requests of the problem's endpoint in the window",
 ("problem_trace_measure", "executions"): "Executions of the problem's statement on the endpoint; a JDBC batch counts once",
 ("problem_trace_measure", "endpoint_statements"): "All statements of the endpoint in the window",
 ("problem_trace_measure", "max_batch_size"): "Largest JDBC batch of the statement; 0 when it did not run",
 ("batch_write_recommendation", "batch_rows"): "Rows one request writes (largest repeat in a request); the verification writes this many",
 ("request_event", "request_id"): "Id of the request, the same as in its statements",
 ("request_event", "source"): "APPLICATION (normal run) or TESTS (made by a test framework)",
 ("request_event", "started_at"): "When the request started (application clock)",
 ("request_event", "duration_ns"): "Time of the whole request in nanoseconds; NULL if not measured",
 ("request_event", "database_ns"): "Time in JDBC calls on the request thread, part of duration_ns",
 ("request_event", "statement_count"): "SQL statements of the request",
 ("request_event", "connection_ns"): "Time the request kept a connection, the use with the most time without SQL; NULL below 0.1 s or if not measured (ADR 0087)",
 ("request_event", "connection_database_ns"): "Time in SQL, commit and rollback during connection_ns",
 ("request_event", "idle_ns"): "Longest time without SQL in a row during connection_ns",
 ("request_event", "idle_since"): "When idle_ns began (application clock)",
 ("request_event", "idle_in_transaction"): "Whether a transaction was open during idle_ns; NULL from an older collector (ADR 0098)",
 ("fix_plan_item", "before_runs"): "Only for a held connection (ADR 0098): runs of the endpoint in the 24 hours before the fix was added",
 ("fix_plan_item", "before_long_holds"): "Runs among them that kept a connection for 1 s or longer",
 ("fix_plan_item", "before_held_median_ns"): "Median time these runs kept a connection; 0 below 0.1 s",
 ("fix_plan_item", "before_held_max_ns"): "Longest time one of these runs kept a connection",
 ("fix_plan_item", "fixed_at"): "When the fix was first seen to work live (ADR 0107); NULL before",
 ("fix_plan_item", "after_requests"): "Requests of the endpoint since the change of the code, counted at `fixed_at`; 0 when no request can show the fix",
 ("fix_plan_item", "after_statements"): "All statements of these requests",
 ("fix_plan_item", "after_executions"): "Executions of the problem's statement in these requests",
 ("fix_plan_item", "after_duration_ns"): "Database time of the problem's statement in these requests",
 ("fix_plan_item", "after_held_median_ns"): "Only for a held connection: median time these requests kept a connection",
 ("fix_plan_item", "after_held_max_ns"): "Longest time one of these requests kept a connection",
 ("project", "application_url"): "Where the application runs, without a slash at the end; for links of the live check (ADR 0107)",
 ("request_event", "app_version"): "Version of the application, sent by the collector (ADR 0090); NULL if not sent",
 ("query_hourly", "hour"): "Start of the UTC hour in which the statements started",
 ("query_hourly", "endpoint_id"): "Request or background work that ran the query; NULL = outside of both",
 ("query_hourly", "code_location_id"): "Place in the code; NULL = no application frame found",
 ("query_hourly", "source"): "APPLICATION (normal run) or TESTS (made by a test framework)",
 ("query_hourly", "duration_bucket"): "duration_bucket(duration_ns): 8 buckets per doubling from 1 microsecond on",
 ("query_hourly", "executions"): "Executions in the bucket",
 ("query_hourly", "failed"): "Executions that ended with an error",
 ("query_hourly", "duration_ns"): "Sum of the execution times",
 ("query_hourly", "min_duration_ns"): "Fastest execution of the bucket",
 ("query_hourly", "max_duration_ns"): "Slowest execution of the bucket",
 ("query_hourly", "rows_read"): "Rows the application read, over the counted executions",
 ("query_hourly", "rows_counted"): "Executions whose rows were counted",
 ("request_event", "failed"): "Response of 500 or above, or a run that ended with an exception; NULL if not reported (ADR 0113)",
 ("request_event", "http_status"): "Status of the response; NULL for background work",
 ("request_event", "attempt"): "Attempt of a Temporal activity, from 1; NULL for other work",
 ("request_event", "waited_ns"): "Time the attempt waited in its task queue; NULL if not known",
 ("endpoint_hourly", "outcomes"): "Requests with a known outcome (ADR 0113)",
 ("endpoint_hourly", "failed"): "Those that ended with an error",
 ("endpoint_hourly", "retried"): "Those that were not the first attempt",
 ("endpoint_hourly", "waits"): "Those with a known waiting time",
 ("endpoint_hourly", "waited_ns"): "Sum of these waiting times",
 ("kafka_lag", "consumer_group"): "Consumer group of the application",
 ("kafka_lag", "topic"): "Kafka topic",
 ("kafka_lag", "messages"): "Unread messages in the partitions of the instance that reported last",
 ("kafka_lag", "reported_at"): "When the platform received the reading",
 ("ingest_batch", "source"): "What the application ran for: APPLICATION or TESTS (ADR 0112)",
 ("endpoint_hourly", "hour"): "Start of the UTC hour in which the requests started",
 ("endpoint_hourly", "source"): "APPLICATION (normal run) or TESTS (made by a test framework)",
 ("endpoint_hourly", "duration_bucket"): "duration_bucket(duration_ns): 8 buckets per doubling from 1 microsecond on; -1 = not measured",
 ("endpoint_hourly", "requests"): "Requests in the bucket",
 ("endpoint_hourly", "duration_ns"): "Sum of the request times; 0 in bucket -1",
 ("endpoint_hourly", "database_ns"): "Sum of the times in the database",
 ("endpoint_hourly", "statement_count"): "Sum of the SQL statements",
 ("endpoint_hourly", "min_duration_ns"): "Fastest request of the bucket; NULL in bucket -1",
 ("endpoint_hourly", "max_duration_ns"): "Slowest request of the bucket; NULL in bucket -1",
 ("mapping_report", "entity_count"): "Number of entities in the report",
 ("mapping_report", "report"): "The report as received: settings, entities (table, id generator, sequence, allocation size) and associations (kind, fetch, tables)",
 ("mapping_report", "received_at"): "When the platform received the report",
 ("mapping_report", "sent_at"): "When the collector sent the report (application clock)",
 ("mapping_report", "orm_version"): "ORM and its version, e.g. Hibernate 6.6.53.Final; NULL if unknown",
 ("version_test", "received_at"): "When the platform received the report",
 ("version_test", "tested_at"): "End of the test (clock of the machine that ran it)",
 ("version_test", "before_version"): "The version that is replaced",
 ("version_test", "after_version"): "The new version",
 ("version_test", "measure"): "Name of the measured work, as endpoint.name",
 ("version_test", "scenario"): "Name of the scenario; NULL when it has none",
 ("version_test", "outcome"): "The answer: DIFFERENT_RESULT, TOO_NOISY, SLOWER, FASTER, NO_DIFFERENCE or INCONCLUSIVE",
 ("version_test", "changed_fingerprints"): "query_fingerprint.fingerprint of the statements that one version sends more often than the other",
 ("version_test", "report"): "The report as received: figures of both versions, time ratio, names of different fields, changed statements",
 ("verification_measurement", "statement_count"): "Statements (round trips) in this run",
 ("verification_status", "is_active"): "True if the job is waiting or running",
 ("user_account", "is_active"): "False = user cannot sign in; row kept for history",
 ("endpoint", "name"): "HTTP method and route template, e.g. GET /owners/{ownerId}, or kind, class and method of background work",
 ("analysis_run", "started_at"): "Start of the run", ("verification_run", "started_at"): "When the snapshot container started",
 ("statement_event", "started_at"): "When the statement started (application clock)",
 ("verification_run", "status"): "Job status (reference verification_status)",
 ("verification_run", "workload_period"): "Period before the start whose recorded executions are replayed (ADR 0086); NULL = all, for older jobs",
 ("endpoint", "kind"): "HTTP, ACTIVITY, JOB, LISTENER, ASYNC or OTHER, computed from the first word of name (ADR 0086)",
 ("verification_run", "progress_step"): "Last step of SCR-08 the worker reported, 2 to 4 (ADR 0103); NULL while the copy is restored and for older jobs",
 ("verification_run", "progress_run"): "Measured run of step 3, counted over both variants; NULL in other steps",
 ("verification_run", "scenario_version_id"): "Stored scenario the job ran (ADR 0042); NULL for a job with the defaults",
 ("scenario_version", "recommendation_id"): "Suggestion whose verification the scenario describes",
 ("scenario_version", "version"): "Version number per suggestion, from 1",
 ("scenario_version", "name"): "Label given by the user; NULL without one",
 ("scenario_version", "document"): "Scenario document of schema version 1 (qopt-scenario/src/main/resources/scenario.schema.json); SQL with placeholders, parameter shapes, fixed parameter values and run settings",
 ("scenario_version", "document_sha256"): "SHA-256 of the document text the API validated (the input of the scenario reader)",
 ("scenario_version", "created_by_user_id"): "Who stored the version; NULL after the user was deleted",
 ("recommendation", "status"): "Life-cycle status (reference recommendation_status)",
 ("problem", "status"): "OPEN, NOT_DETECTED or WONT_FIX (reference problem_status)",
 ("problem", "wont_fix_reason"): "Why the team will not fix it (ADR 0099); set only with status WONT_FIX",
 ("problem", "wont_fix_at"): "When it was marked WONT_FIX",
 ("problem", "wont_fix_by_user_id"): "Who marked it; NULL after the user was deleted",
 ("problem", "type"): "Detector that found it (reference problem_type)",
 ("assistant_answer", "provider"): "Who answered: the configured provider, e.g. stub",
 ("assistant_answer", "model"): "Model name and version the provider reported; NULL when there was no answer",
 ("assistant_answer", "prompt_sha256"): "SHA-256 of the prompt; answers are cached by it, the prompt is not stored",
 ("assistant_answer", "input_tokens"): "Tokens of the prompt as the provider counted them",
 ("assistant_answer", "output_tokens"): "Tokens of the answer as the provider counted them",
 ("assistant_answer", "outcome"): "USED (candidates stored), NO_ANSWER, INVALID (not the answer format) or UNSAFE (refused by the safety checks)",
 ("assistant_answer", "outcome_note"): "Why an answer was not used",
 ("assistant_answer", "answer"): "The answer as JSON (explanation and candidates); NULL without an answer",
 ("assistant_answer", "answered_at"): "When the answer was stored",
 ("assistant_recommendation", "answer_id"): "Assistant answer",
 ("assistant_recommendation", "recommendation_id"): "Recommendation the answer produced",
}

SQL = r"""
SELECT json_agg(t ORDER BY t.table_name) FROM (
 SELECT c.relname AS table_name,
  (SELECT json_agg(json_build_object('name', a.attname, 'type', format_type(a.atttypid, a.atttypmod),
        'notnull', a.attnotnull, 'default', pg_get_expr(d.adbin, d.adrelid),
        'identity', a.attidentity <> '') ORDER BY a.attnum)
     FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
    WHERE a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped) AS columns,
  (SELECT json_agg(json_build_object('name', k.conname, 'type', k.contype, 'def', pg_get_constraintdef(k.oid),
        'cols', (SELECT array_agg(a.attname ORDER BY a.attnum) FROM pg_attribute a WHERE a.attrelid = c.oid AND a.attnum = ANY (k.conkey)))
        ORDER BY k.contype, k.conname)
     FROM pg_constraint k WHERE k.conrelid = c.oid) AS constraints,
  (SELECT json_agg(json_build_object('name', i.relname, 'def', pg_get_indexdef(i.oid)) ORDER BY i.relname)
     FROM pg_index x JOIN pg_class i ON i.oid = x.indexrelid
    WHERE x.indrelid = c.oid AND NOT EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conindid = i.oid)) AS indexes,
  (SELECT json_agg(tg.tgname ORDER BY tg.tgname) FROM pg_trigger tg WHERE tg.tgrelid = c.oid AND NOT tg.tgisinternal) AS triggers
 FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
 WHERE n.nspname = 'public' AND c.relkind = 'r') t
"""

def main():
    out = subprocess.run(["psql", "-X", "-At", "-d", os.environ.get("PGDATABASE", "qopt"), "-c", SQL],
                         check=True, capture_output=True, text=True).stdout
    tables = {t["table_name"]: t for t in json.loads(out)}
    listed = [t for _, _, ts in BLOCKS for t in ts]
    missing = set(tables) - set(listed)
    if missing:
        sys.exit(f"tables without a block: {missing}")
    L = ["# Data dictionary", "",
         "Generated by `tools/gen_data_dictionary.py` from a database built with `run_all.sh` (types, keys, constraints "
         "and indexes come from the PostgreSQL catalog) plus the descriptions in the script. Do not edit by hand; "
         "change the DDL or the descriptions and run the script again.", "",
         f"**{len(tables)} tables in {len(BLOCKS)} blocks.** One schema (`public`), one layer: this is a transactional "
         "(OLTP) database, there are no staging or data-mart layers (see `design.md`, section 1). Abbreviations: "
         "PK = primary key, FK = foreign key, UQ = unique, NN = NOT NULL (column must have a value).", "",
         "Common data types: `bigint` identity for surrogate keys; `timestamptz` (timestamp with time zone) for all "
         "points in time; `bigint` nanoseconds for durations (exact integers, no rounding); `double precision` for "
         "planner estimates and statistical values (the statistics module computes in double precision); `numeric` for "
         "configured decimal settings; `char(64)` for SHA-256 hex digests; `varchar(20)` codes referencing "
         "reference tables; `jsonb` only in the five documented places (see `design.md`, section 3.4).", ""]
    L.append("## Contents")
    for title, _, ts in BLOCKS:
        L.append(f"- {title}: " + ", ".join(f"[{t}](#{t})" for t in ts))
    L.append("")
    for title, intro, ts in BLOCKS:
        L += [f"## {title}", "", intro, ""]
        for tn in ts:
            t = tables[tn]
            purpose, quality = TABLES[tn]
            cons = t["constraints"] or []
            pk = next((k for k in cons if k["type"] == "p"), None)
            pkcols = set(pk["cols"]) if pk else set()
            fk_by_col, uq_by_col, chk_by_col = {}, {}, {}
            for k in cons:
                for col in (k["cols"] or []):
                    if k["type"] == "f":
                        ref = k["def"].split("REFERENCES ")[1].split(")")[0] + ")"
                        fk_by_col.setdefault(col, []).append(ref)
                    elif k["type"] == "u":
                        uq_by_col.setdefault(col, []).append(k["name"])
                    elif k["type"] == "c" and len(k["cols"]) == 1:
                        chk_by_col.setdefault(col, []).append(k["def"].replace("CHECK ", "", 1))
            L += [f"### {tn}", "", f"**Purpose.** {purpose}", "", f"**Data quality.** {quality}", "",
                  "| Column | Type | NN | Keys | Default | Checks | Description |", "|---|---|---|---|---|---|---|"]
            for c in t["columns"]:
                n = c["name"]
                keys = []
                if n in pkcols: keys.append("PK")
                for r in fk_by_col.get(n, []): keys.append("FK → " + r)
                if n in uq_by_col: keys.append("UQ")
                default = "identity" if c["identity"] else " ".join((c["default"] or "").split())
                checks = "; ".join(chk_by_col.get(n, []))
                desc = COLS_T.get((tn, n)) or COLS.get(n)
                if desc is None:
                    sys.exit(f"no description for {tn}.{n}")
                esc = lambda s: s.replace("|", "\\|")
                L.append(f"| `{n}` | {c['type']} | {'yes' if c['notnull'] else ''} | {esc(', '.join(keys))} | "
                         f"{esc('`'+default+'`' if default else '')} | {esc('`'+checks+'`' if checks else '')} | {esc(desc)} |")
            multi = [k for k in cons if k["type"] in ("u", "f", "c") and len(k["cols"] or []) != 1
                     or (k["type"] == "f" and len(k["cols"]) > 1) or (k["type"] == "u" and len(k["cols"]) > 1)]
            if multi:
                L += ["", "Table constraints:"]
                seen = set()
                for k in multi:
                    if k["name"] in seen: continue
                    seen.add(k["name"])
                    L.append(f"- `{k['name']}`: `{' '.join(k['def'].split())}`")
            if t["indexes"]:
                L += ["", "Indexes (besides primary key and unique constraints):"]
                for i in t["indexes"]:
                    L.append(f"- `{i['def'].replace(' public.', ' ').replace('CREATE ', '', 1)}`")
            if t["triggers"]:
                L += ["", "Triggers: " + ", ".join(f"`{x}`" for x in t["triggers"])]
            L.append("")
    sys.stdout.write("\n".join(L) + "\n")

if __name__ == "__main__":
    main()
