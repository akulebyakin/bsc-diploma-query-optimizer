# qopt-platform

Spring Boot 4 platform (ADR 0007, ADR 0008). Implemented so far: project registration with ingest tokens (US7.1), the ingest API with storage (PLAN.md Phase 2a steps 4 and 6), and on-demand analysis with detection (US2.1, US2.2) and recommendations (US3.1, US3.2), all `UNVERIFIED` (steps 7 and 8). Verification and the UI come in later steps.

## Run
```bash
cp .env.example .env                                   # then set every password in .env
docker compose up -d                                   # metadata database on 127.0.0.1:55433
set -a; . ./.env; set +a                               # export the variables for the platform
./mvnw -pl qopt-platform -am spring-boot:run
```
`QOPT_ADMIN_PASSWORD`, `QOPT_DB_APP_PASSWORD` and `QOPT_DB_ADMIN_PASSWORD` are required; there are no default
passwords and the platform does not start without them. The data source connects as `qopt_app` (`QOPT_DB_APP_USER`),
Flyway as `app_admin` (`QOPT_DB_ADMIN_USER`); see `docs/database/security.md`. Other settings: `.env.example`.

## Access (NFR5)
| Path | Authentication | CSRF |
|---|---|---|
| `POST /api/v1/ingest/batches` | `Authorization: Bearer <project token>` only; admin credentials are not accepted | off (non-browser client) |
| everything else (`/`, `/projects`, `POST /api/v1/projects`, `/api/v1/projects/{id}/analysis`, `/problems`, `/recommendations`) | platform user with the role `ADMINISTRATOR`, HTTP Basic with e-mail and password | on |

**Users (US7.2).** Users and roles are stored in `user_account` and `user_role`; sign-in is by e-mail regardless of letter case, inactive users are refused, roles become authorities `ROLE_DEVELOPER`, `ROLE_TECH_LEAD`, `ROLE_DBA`, `ROLE_ADMINISTRATOR`. Passwords are stored only as bcrypt hashes (`{bcrypt}$2a$10$...`); a `CHECK` constraint in the database rejects anything that is not bcrypt or Argon2id. At start-up, if no active administrator exists, one is created from `QOPT_ADMIN_USER` (an e-mail address) and `QOPT_ADMIN_PASSWORD`; an existing user's password is never overwritten. Every transaction made for a signed-in user starts with `SET LOCAL qopt.current_user_id` (`CurrentUserTransactionManager`), which the audit and history triggers read. `last_login_at` is written at most once a minute, because HTTP Basic authenticates every request. Only `ADMINISTRATOR` has access for now; access rules for the other roles come with the UI.

## Register a project
UI: open `/projects`, enter a name. The token is shown once on the result page and cannot be recovered; only its SHA-256 digest is stored.

REST: `POST /api/v1/projects` with `{"name": "..."}` answers `201` with `{id, name, createdAt, token}`; `409` for a taken name, `400` for a blank name. CSRF protection is on for this endpoint, so a non-browser client first reads the CSRF token from the `/projects` form (keeping the session cookie) and sends it as `X-CSRF-TOKEN`.

## Ingest
Contract: `qopt-protocol/README.md`. Answers:
- `202` stored, body `{batchId, statements}`;
- `401` missing or invalid token, nothing read or stored;
- `400` malformed JSON, contract violation (e.g. missing `appName`, negative duration), unknown field (a field outside the contract could carry a value, NFR4), unknown `protocolVersion`, body larger than `QOPT_INGEST_MAX_BODY_SIZE` (default 8 MB) or more than `QOPT_INGEST_MAX_STATEMENTS` statements (default 5000), field longer than its column, NUL character in a string, timestamp outside 1970-01-01..9999-12-31, `lineNumber` below -1; nothing stored;
- `415` content type other than `application/json`;
- `500` database failure (should not happen for a validated batch); the transaction is rolled back and only the exception type is logged, because database messages contain the bound row.

Memory: the body is buffered in full (up to `QOPT_INGEST_MAX_BODY_SIZE`) and then parsed into records, so one in-flight request can hold a few times that limit in heap (roughly 30-40 MB at the 8 MB default, not measured); concurrent requests are bounded only by the Tomcat thread pool (200 by default). Lower the limit or the pool if the platform runs with a small heap.

A batch and its statements are stored in one transaction. Since `V7` the workload tables are in third normal form: `ingest_batch`, `statement_event` and, stored once per project and referenced, `statement_text`, `query_fingerprint`, `endpoint` and `code_location` (`docs/database/design.md` section 2). Shared rows are created with `INSERT ... ON CONFLICT DO NOTHING` in sorted key order, so parallel batches with the same SQL create no duplicates. A blank `requestId`, `endpoint`, `location.className` or `location.methodName` is rejected with `400` (the database stores a missing value as NULL and rejects blank strings). Request bodies, SQL text and parser messages are never logged; log lines carry project id, batch id and counts.

## Analysis (PLAN.md Phase 2a steps 7 and 8)
Admin JSON API, project `{id}` from registration:

| Request | Answer |
|---|---|
| `POST /api/v1/projects/{id}/analysis` | runs the analysis synchronously, `200` with the run summary (`statements`, `requests`, thresholds, `fullScanStatus` `DONE`, `PARTIAL` or `SKIPPED` with `fullScanNote`, `plansExplained`, `plansFailed`, problem and recommendation counts of this run); `404` unknown project. CSRF token required (admin chain). |
| `GET /api/v1/projects/{id}/analysis` | summary of the latest run; `404` if none |
| `GET /api/v1/projects/{id}/problems?endpoint=&type=&status=` | problems (US5.1 data): type `N_PLUS_ONE` or `FULL_SCAN`, status `OPEN` or `NOT_DETECTED`; each with endpoint, statement, calls, total time, share of endpoint time, code location, and `nPlusOne` or `fullScan` details |
| `GET /api/v1/projects/{id}/recommendations?problemId=&kind=&status=` | recommendations: kind `CREATE_INDEX` or `N_PLUS_ONE_FIX`, status `UNVERIFIED` |

Filters are optional and case-insensitive; an unknown type, kind or status is `400`. Runs are kept in `analysis_run` (migration `V4__analysis.sql`). Logs carry counts and fingerprints, never SQL text.

**Stable identity.** Problems are keyed by type, fingerprint, endpoint and (for a full scan) table; recommendations by problem, kind and (for an index) the DDL. A run upserts them, so ids stay the same across runs and status is kept, and verification results (wave 3) keep their reference. An `OPEN` problem that a run does not detect becomes `NOT_DETECTED` (with its recommendations kept) and is `OPEN` again when detected again.

**Fingerprint.** The collector's normalized SQL (literals already `?`) with whitespace collapsed, lower case outside double-quoted identifiers and every `IN (?, ..., ?)` written as `in (?)`. Text and SHA-256 are computed at ingest and stored once per project in `query_fingerprint`; every SQL text references its fingerprint. Migration `V7_1` (Java, because the text comes from `Fingerprints.normalize`) filled them for rows stored before `V7`, including rows that had no fingerprint yet.

**US2.1 N+1.** Within one request (`request_id`), a query (SELECT or WITH, after leading comments) followed by at least `QOPT_ANALYSIS_N_PLUS_ONE_THRESHOLD` (default 10) statements of one fingerprint that has at least one placeholder. Repeated writes (e.g. a DELETE per row in a loop) are not N+1: they are a batching problem with another fix, so they are left out. The repeats need not be consecutive (PetClinic interleaves `pets` and `visits`). Parent = nearest earlier statement with another fingerprint. Statements outside a request are ignored. No bind values are stored, so repeats with identical values (the same row read again) cannot be told apart from N+1 loads and are counted. One problem per endpoint and repeated fingerprint: repeat count max and median per affected request, affected requests, calls, most frequent code location, most frequent parent statement, share of the endpoint's total statement time.

**US2.2 full scans.** Needs an analysis database (below). SELECT fingerprints are planned with `EXPLAIN (GENERIC_PLAN, VERBOSE, FORMAT JSON)` (PostgreSQL 16+), largest total time first, `?` rewritten as `$1..$n` without values. Two planning aids replace a placeholder by a constant (ADR 0005 amendment): a parameter whose stored value shapes include a prefix pattern (trailing `%`, no leading `%`) is planned as `'a%'`, because a pattern index can be used only with a constant; an `ESCAPE ?` placeholder (Hibernate's masked `escape '\'`) is planned as the backslash. A `Seq Scan` on a table whose estimated rows (`pg_class.reltuples`) exceed `QOPT_ANALYSIS_FULL_SCAN_ROW_THRESHOLD` (default 10,000) gives one problem per endpoint with schema, table, estimated rows, plan rows and filter; the table is resolved by the schema from the plan. Tables never analyzed (`reltuples = -1`) are listed in the run note, not skipped silently. Statements that cannot be planned (for example a masked literal where PostgreSQL needs a constant) are counted in `plansFailed`. The step stops at `QOPT_ANALYSIS_MAX_PLANNING_TIME` (default 60 s) or after `QOPT_ANALYSIS_MAX_FINGERPRINTS` (default 1000) fingerprints; the run is then `PARTIAL` and the note says how many were planned.

**US3.1 index.** From the scan filter (a conjunction of `column op value`; a filter with `OR` gives nothing): equality columns first, then the first range column (a btree uses one range column for its index condition). A `LIKE` counts as a range column when at least one stored execution bound a prefix pattern. If the column's collation does not sort by bytes or code points (anything but libc `C`/`POSIX` and the builtin provider; ICU never does; the database default is resolved with `datlocprovider`), the column gets the pattern operator class of its type: `text_pattern_ops`, `varchar_pattern_ops` or `bpchar_pattern_ops`; other types (e.g. `citext`, which compares case-insensitively) get no index and a reason. A recommendation that an existing valid, non-partial btree index covers (`pg_index`, leading columns and operator class) is skipped. Output: a `CREATE INDEX` statement with all identifiers quoted; a name over 63 characters is cut and ends with a hash of the full name.

**US3.2 N+1 fix.** From the repeated statement's `[alias.]fk = ?` on its first table: child table, foreign key column, parent table (foreign key in the analysis database if available, else the first table of the parent statement), code location, three ORM changes (`@BatchSize(size = n)` on the association, `hibernate.default_batch_fetch_size`, `JOIN FETCH` or an entity graph at the code location), `n` = next power of two at or above the largest repeat count, between 16 and 256. Entity and association names are not visible in SQL, so the association is named `parent -> child.fk` (PLAN.md cut-order fallback). Stored for verification: before SQL, after-SQL template (`fk = ?` replaced by `fk in ({ids})`; `NPlusOneAdvisor.expand(template, n)` writes `n` placeholders), parent SQL, foreign key column, and a supporting index on the foreign key if the analysis database shows none. The after-variant is generated only when `fk = ?` is the only predicate and at most an `ORDER BY` without `LIMIT`/`OFFSET`/`FETCH` follows; otherwise `afterSqlTemplate` is null and `afterSqlNote` says why (a row limit would apply to the whole batch, other predicates may not rewrite safely).

**Database logic (V10, V11).** An analysis run ends with `CALL complete_analysis_run(run_id)` in its transaction (problem statuses). The problem list reads `v_problem_list`, recommendations read `v_recommendation_overview`, verification summaries `v_verification_summary`. Storing a verdict finishes the job and sets an unverified recommendation to VERIFIED (trigger). A status change by a tech lead (`AnalysisRepository.changeRecommendationStatus`) sets `qopt.status_reason` for the history row. `EndpointStatsRefresher` refreshes `mv_endpoint_daily_stats` every 15 minutes as its owner `app_admin` (`docs/database/security.md`).

**Analysis database.** `QOPT_ANALYSIS_JDBC_URL`, `QOPT_ANALYSIS_USERNAME`, `QOPT_ANALYSIS_PASSWORD` (blank username or password = unset). It must be a copy restored from a project snapshot, never the target database (ADR 0005); the platform never connects to the target database. Use a non-superuser role with SELECT on the copy only. The session is read-only (`default_transaction_read_only`), uses the driver's simple query protocol (the extended protocol makes the server expect values for `$n`), has a statement timeout, runs `EXPLAIN` without `ANALYZE` (nothing is executed) and refuses statements containing `;` other than one trailing `;`. Without a URL, or if the database is unreachable or older than PostgreSQL 16, US2.2 and US3.1 are skipped and the run says why; US2.1 and US3.2 still run. Wave 3 replaces this setting with the snapshot restore of `qopt-replay`.

**Known limits.**
- PetClinic's `pets` N+1 repeats 5 times per owner list page (page size 5), below the threshold of 10, so it is not reported: a known detector miss (false negative in Exp.1), decided on 2026-10-28.
- The k-th `?` is mapped to JDBC parameter k only up to the first literal that the collector masked; after that, value shapes may belong to another parameter. Statements of one fingerprint with IN lists of different lengths shift the parameter indexes after the list, so their value shapes are merged across different parameters. Hibernate's `escape '\'` is masked together with the rest of the statement, so `like ? escape ?` keeps parameter 1 right.
- A generic plan uses default selectivities, not those of real values; the prefix literal `'a%'` is a planning aid, not a measured value. Whether an index helps the workload is decided by verification with synthesized values.
- Shares of endpoint time (US2.4) are per problem; a fingerprint that is both an N+1 and a full scan is counted in both, so the shares of one endpoint can add up to more than 100%.
- Hibernate 6 batch fetching on PostgreSQL may emit `= any (?)` with an array instead of `IN (...)`; the after-variant follows ADR 0005 (`IN` list).
- The analysis keeps one request's statements in memory at a time, and each run reads all statements of the project; the N+1 part has no time limit.

## Retired server pages (ADR 0011)
The user interface is `qopt-web`. The earlier Thymeleaf and htmx pages stay in this module until the platform
implements the JSON API, because integration tests such as `PetClinicAnalysisIT` and `VerificationIT` still drive
analysis and verification through them. They are served only with `QOPT_WEB_SERVER_PAGES_ENABLED=true` (default
false). Their assets are served from the platform itself (no CDN):

| Asset | Where | Licence |
|---|---|---|
| htmx 2.0.6 | WebJar `org.webjars.npm:htmx.org` | 0BSD |
| Geist, Geist Mono (variable fonts) | `src/main/resources/static/fonts/` | SIL Open Font License 1.1 (`OFL-Geist.txt`) |
| Lucide icons (subset) | `src/main/resources/static/icons/sprite.svg` | ISC |
| Thymeleaf Extras Spring Security | Maven dependency | Apache-2.0 |

They have no accessibility check of their own; accessibility is checked in `qopt-web`, the interface that is shipped.

## Tests
- `*Test` (no Docker): token generation and digest, batch validation, ingest controller with mocked storage, `EndpointSecurityTest` (NFR5: every mapped endpoint is 401 without credentials). Analysis: fingerprints, N+1 rule on synthetic events (threshold 9/10/11, interleaved requests, statements outside a request, grouping), recorded EXPLAIN JSON fixtures (`src/test/resources/plans/`), filter parsing, index derivation (equality, range, prefix LIKE, existing-index skip), N+1 fix and after-variant rules, skip, failure, `PARTIAL` and no-statistics paths of the analysis, planning SQL (prefix literal, escape, comments, `??`).
- `*IT` (Testcontainers `postgres:18.0`): registration -> ingest -> rows, invalid token -> 401 and no rows, malformed or oversized batch -> 400 and no rows, UI registration; `MetadataDbScannerIT` (NFR4 at platform level). `PetClinicAnalysisIT`: spike-shaped events, analysis database with the PetClinic tables and seeded data (`src/test/resources/petclinic/`, 20,000 owners): `visits` N+1 found, `pets` not, `owners.last_name` full scan, `text_pattern_ops` index; after applying it on the copy the plan uses the index and a re-analysis no longer reports the full scan (`NOT_DETECTED`); `@BatchSize` fix with the `IN` after-variant; ids stable across runs; fingerprints and SQL texts stored once at ingest. `WorkloadMigrationIT`: a database at V6 with the same batches in the old wide form migrates and gives the same problems and recommendations; 8 parallel ingests create no duplicate shared rows. `AnalysisWithoutDatabaseIT`: US2.2 skipped and reported.
- `testsupport.MetadataDbScanner` searches every `text`, `varchar`, `char` and `jsonb` column of the metadata database for marker strings; reuse it for the end-to-end NFR4 test.
