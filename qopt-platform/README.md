# qopt-platform

Spring Boot 4 platform (ADR 0007, ADR 0008). Implemented so far: project registration with ingest tokens (US7.1), the ingest API with storage (PLAN.md Phase 2a steps 4 and 6), and on-demand analysis with detection (US2.1, US2.2) and recommendations (US3.1, US3.2), all `UNVERIFIED` (steps 7 and 8). Verification and the UI come in later steps.

## Run
```bash
docker compose up -d                                   # metadata database on 127.0.0.1:55433
QOPT_ADMIN_PASSWORD=<choose one> ./mvnw -pl qopt-platform -am spring-boot:run
```
`QOPT_ADMIN_PASSWORD` is required; the platform does not start without it. Other settings: `.env.example`.

## Access (NFR5)
| Path | Authentication | CSRF |
|---|---|---|
| `POST /api/v1/ingest/batches` | `Authorization: Bearer <project token>` only; admin credentials are not accepted | off (non-browser client) |
| everything else (`/`, `/projects`, `POST /api/v1/projects`, `/api/v1/projects/{id}/analysis`, `/problems`, `/recommendations`) | administrator, HTTP Basic (`QOPT_ADMIN_USER`, `QOPT_ADMIN_PASSWORD`) | on |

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

A batch and its statements are stored in one transaction (`ingest_batch`, `statement_event`, migration `V3__ingest.sql`). Request bodies, SQL text and parser messages are never logged; log lines carry project id, batch id and counts.

## Analysis (PLAN.md Phase 2a steps 7 and 8)
Admin JSON API, project `{id}` from registration:

| Request | Answer |
|---|---|
| `POST /api/v1/projects/{id}/analysis` | runs the analysis synchronously, `200` with the run summary (`statements`, `requests`, thresholds, `fullScanStatus` `DONE` or `SKIPPED` with `fullScanNote`, `plansExplained`, `plansFailed`, problem and recommendation counts); `404` unknown project. CSRF token required (admin chain). |
| `GET /api/v1/projects/{id}/analysis` | summary of the latest run; `404` if none |
| `GET /api/v1/projects/{id}/problems?endpoint=&type=&status=` | problems (US5.1 data): type `N_PLUS_ONE` or `FULL_SCAN`, status `OPEN`; each with endpoint, statement, calls, total time, share of endpoint time, code location, and `nPlusOne` or `fullScan` details |
| `GET /api/v1/projects/{id}/recommendations?problemId=&kind=&status=` | recommendations: kind `CREATE_INDEX` or `N_PLUS_ONE_FIX`, status `UNVERIFIED` |

Filters are optional and case-insensitive; an unknown type, kind or status is `400`. Each run replaces the project's problems and recommendations; runs are kept in `analysis_run` (migration `V4__analysis.sql`). Logs carry counts and fingerprints, never SQL text.

**Fingerprint.** The collector's normalized SQL (literals already `?`) with whitespace collapsed, lower case outside double-quoted identifiers and every `IN (?, ..., ?)` written as `in (?)`. SHA-256 of that text is stored per statement (`statement_event.fingerprint`); the analysis fills it for rows that have none, so ingest is unchanged.

**US2.1 N+1.** Within one request (`request_id`), a statement followed by at least `QOPT_ANALYSIS_N_PLUS_ONE_THRESHOLD` (default 10) statements of one fingerprint that has at least one placeholder. The repeats need not be consecutive (PetClinic interleaves `pets` and `visits`). Parent = nearest earlier statement with another fingerprint. Statements outside a request are ignored. One problem per endpoint and repeated fingerprint: repeat count max and median per affected request, affected requests, calls, most frequent code location, most frequent parent statement, share of the endpoint's total statement time.

**US2.2 full scans.** Needs an analysis database (below). Every SELECT fingerprint is planned with `EXPLAIN (GENERIC_PLAN, FORMAT JSON)` (PostgreSQL 16+), `?` rewritten as `$1..$n`, no parameter values. A `Seq Scan` on a table whose estimated rows (`pg_class.reltuples`) exceed `QOPT_ANALYSIS_FULL_SCAN_ROW_THRESHOLD` (default 10,000) gives one problem per endpoint with table, estimated rows, plan rows and filter. Statements that cannot be planned (for example a masked literal where PostgreSQL needs a constant) are counted in `plansFailed`.

**US3.1 index.** From the scan filter (a conjunction of `column op value`; a filter with `OR` gives nothing): equality columns first, then the first range column (a btree uses one range column for its index condition). A `LIKE` counts as a range column when at least one stored execution bound a prefix pattern (value shape: trailing `%`, no leading `%`); under a collation other than `C`/`POSIX` the column gets `text_pattern_ops`. A recommendation that an existing valid, non-partial btree index covers (`pg_index`, leading columns and operator class) is skipped. Output: a named `CREATE INDEX` statement.

**US3.2 N+1 fix.** From the repeated statement's `where [alias.]fk = ?`: child table, foreign key column, parent table (foreign key in the analysis database if available, else the first table of the parent statement), code location, three ORM changes (`@BatchSize(size = n)` on the association, `hibernate.default_batch_fetch_size`, `JOIN FETCH` or an entity graph at the code location), `n` = next power of two at or above the largest repeat count, between 16 and 256. Entity and association names are not visible in SQL, so the association is named `parent -> child.fk` (PLAN.md cut-order fallback). Stored for verification: before SQL, after-SQL template (`fk = ?` replaced by `fk in ({ids})`; `NPlusOneAdvisor.expand(template, n)` writes `n` placeholders), parent SQL, foreign key column, and a supporting index on the foreign key if the analysis database shows none.

**Analysis database.** `QOPT_ANALYSIS_JDBC_URL`, `QOPT_ANALYSIS_USERNAME`, `QOPT_ANALYSIS_PASSWORD`. It must be a copy restored from a project snapshot, never the target database (ADR 0005); the platform never connects to the target database. The session is read-only (`default_transaction_read_only`), has a statement timeout, runs `EXPLAIN` without `ANALYZE` (nothing is executed) and refuses statements containing `;`. Without a URL, or if the database is unreachable or older than PostgreSQL 16, US2.2 and US3.1 are skipped and the run says why; US2.1 and US3.2 still run. Wave 3 replaces this setting with the snapshot restore of `qopt-replay`.

**Known limits.**
- PetClinic's `pets` N+1 repeats 5 times per owner list page (page size 5), below the threshold of 10, so it is not reported: a known detector miss (false negative in Exp.1), decided on 2026-10-28.
- The k-th `?` is mapped to JDBC parameter k only up to the first literal that the collector masked; after that, value shapes may belong to another parameter. Hibernate's `escape ''` is masked together with the rest of the statement, so `like ? escape ?` keeps parameter 1 right.
- A generic plan uses default selectivities, not the selectivity of real values; a statement whose plan depends on its values may be flagged or missed. Verification with synthesized values decides (ADR 0005 amendment).
- Hibernate 6 batch fetching on PostgreSQL may emit `= any (?)` with an array instead of `IN (...)`; the after-variant follows ADR 0005 (`IN` list).
- The analysis keeps one request's statements in memory at a time, and each run reads all statements of the project.

## Tests
- `*Test` (no Docker): token generation and digest, batch validation, ingest controller with mocked storage, `EndpointSecurityTest` (NFR5: every mapped endpoint is 401 without credentials). Analysis: fingerprints, N+1 rule on synthetic events (threshold 9/10/11, interleaved requests, statements outside a request, grouping), recorded EXPLAIN JSON fixtures (`src/test/resources/plans/`), filter parsing, index derivation (equality, range, prefix LIKE, existing-index skip), N+1 fix, skip and failure paths of the analysis.
- `*IT` (Testcontainers `postgres:18.0`): registration -> ingest -> rows, invalid token -> 401 and no rows, malformed or oversized batch -> 400 and no rows, UI registration; `MetadataDbScannerIT` (NFR4 at platform level). `PetClinicAnalysisIT`: spike-shaped events, analysis database with the PetClinic tables and seeded data (`src/test/resources/petclinic/`, 20,000 owners): `visits` N+1 found, `pets` not, `owners.last_name` full scan, `text_pattern_ops` index (and the plan on the copy changes to an index scan after it), `@BatchSize` fix with the `IN` after-variant. `AnalysisWithoutDatabaseIT`: US2.2 skipped and reported.
- `testsupport.MetadataDbScanner` searches every `text`, `varchar`, `char` and `jsonb` column of the metadata database for marker strings; reuse it for the end-to-end NFR4 test.
