# Test data and reference data

## Reference data (fixed values)

`sql/10_reference_data.sql` fills the 8 reference tables: 4 roles, 2 problem types, 2 problem statuses, 3
recommendation kinds, 4 recommendation statuses with 6 allowed transitions, 5 verification statuses, 4 verdicts.
It is idempotent (`ON CONFLICT DO UPDATE`); in the application it is the repeatable migration `R__reference_data.sql`.

## Test data

`sql/20_test_data.sql` is synthetic data for development, demonstration and tests, not production data or
experiment results: every number is made up, names are fictional, e-mail addresses use `example.org`. `run_all.sh`
loads it as `app_admin`, as the migration job does. In the application the same
statements are `db/testdata/R__test_data.sql` (kept in step by `TestDataScriptTest`), loaded only with the Spring
profile `demo`, after all migrations and through the normal tables, so every trigger fires.

Volume after loading: 1406 statements in 4 batches, 10 SQL texts in 9 fingerprint groups, 6 endpoints, 6 code
locations, 3 projects, 3 snapshots, 4 analysis runs, 5 problems with 7 detections, 5 recommendations, 5
verifications with 52 raw run times and 2 verdicts, 6 users, 28 audit entries (exact counts are printed by
`run_all.sh`).

`sql/21_test_data_checks.sql` adds examples of the 7 checks of batch 1 of the check catalog
([`../checks/README.md`](../checks/README.md), C03-C09) to the same two projects: 8 problems with their facts
(`problem_fact`, the names, labels and advice texts of the worker's checks), 2 new endpoints, 3 code locations, 5
fingerprints and 522 statements in one batch. It only adds rows and takes its times from the newest analysis run of
each project, so it can also be loaded into a database that already holds `20_test_data.sql` and was used (the
production demo account, [`../demo-account.md`](../demo-account.md)); it refuses to run twice. In the application it
is `db/testdata-checks/R__test_data_checks.sql` (profile `demo` only, kept in step by `TestDataScriptTest`). The
integration tests load `db/testdata` alone, so their data set does not change.

| Check | Project, endpoint | What the data show |
|---|---|---|
| C03 `REPEATED_QUERY` | `orders-service`, `GET /orders/{id}` | the currency table (`select ... from currencies`, no parameter) read 3-4 times per request |
| C04 `CHATTY_REQUEST` | `orders-service`, `POST /orders/import` | 57-87 statements per request, median 72 |
| C05 `WRITE_ONE_BY_ONE` | `orders-service`, `POST /orders/import` | one `insert into order_items` per line, JDBC batch size 1 |
| C06 `SEQUENCE_PER_ROW` | `orders-service`, `POST /orders/import` | one `select nextval(?)` per line (allocation size 1) |
| C07 `PAGE_COUNT_SCAN` | `petclinic-demo`, `GET /owners` | the count query of the paged owner search scans `owners` |
| C08 `UNBOUNDED_RESULT` | `orders-service`, `GET /products/export` | all products without `LIMIT`, planner estimate 48,250 rows |
| C09 `DUPLICATE_INDEX` | `petclinic-demo`, no endpoint | `pets_name_idx1` and `vets_last_name_idx1`, copies left by `spring.sql.init.mode=always` |

Scenario: two applications. `petclinic-demo` mirrors the Spring PetClinic case of the project (N+1 on
`Pet.visits`, full scan on `owners.last_name`); `orders-service` is an invented second application.

## Edge cases covered

| Area | Edge case | Where |
|---|---|---|
| Users | User with two roles; user with no role; inactive user with a role; user who never signed in; e-mail with capital letters; name with several words | `user_account`, `user_role` |
| Passwords | bcrypt with and without the `{bcrypt}` prefix of Spring Security | `user_account` |
| Projects | Project without any data and without a snapshot | `empty-project` |
| Snapshots | Two snapshots of one project, an older one used by a failed job | `database_snapshot` |
| Ingest | Batch with dropped events (collector queue full); empty batch (0 statements) | `ingest_batch` |
| Statements | Statement outside an HTTP request (no endpoint, no request id, no code location); failed statement; JDBC batch of 3 rows; zero duration; code location without line number (-1); two IN-list lengths that share one fingerprint | `statement_event` |
| Analysis | Runs with full-scan step DONE, PARTIAL (time limit) and SKIPPED (no snapshot) | `analysis_run` |
| Problems | Problem found in two runs; problem found only in the older run, set to NOT_DETECTED by the procedure; N+1 below the threshold (pets query repeats 5 times, not reported); N+1 with 9 repeats found only by a run with a lowered threshold of 8; N+1 without a resolved parent statement | `problem`, `problem_detection`, `n_plus_one_evidence` |
| Recommendations | All three kinds; N+1 fix without an after-variant (note instead) and with an empty change list; generated proposal (origin ASSISTANT) | `recommendation` and subtype tables |
| Verification | Verdict IMPROVES then ACCEPTED; verdict INCONCLUSIVE with a noisy baseline and an added latency of 1 ms; FAILED with reason; QUEUED (the only active job of its recommendation); REFUSED with reason | `verification_*` |
| History | Status history written by trigger with user and reason; audit entries with actor | `recommendation_status_history`, `audit_log` |

## Negative tests

`sql/90_check_constraints.sql` (as the owner `app_admin`, 24 cases) and `sql/91_check_read_role.sql` (as `qopt_report`, 9
cases) try invalid operations and fail if any of them is accepted: plain-text, MD5 and unsalted SHA-256 passwords,
duplicate e-mail in other letter case, rows that mix projects, out-of-range values, wrong detail type, forbidden
status transitions, a second active verification, fewer than 10 repetitions and evidence after the verdict (writes
to reference data, audit log and history are refused by the rights of every service: `DatabasePrivilegesIT`); for
the read-only role: reading clear-text personal data, token digests,
any write and any structure change.
