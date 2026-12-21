# Manual end-to-end test on Spring PetClinic (2026-11-27)

Exploratory system test with a real application: PetClinic on PostgreSQL, connected through the collector, with
three defects injected one at a time (plus a baseline). One machine, one data set, single runs: shows that the
mechanism works, not an effect size (that is Exp.1-2).

```mermaid
flowchart LR
  R[Register project] --> S[Start PetClinic<br/>with the key] --> L[Send load] --> C[Add DB copy] --> A[Analysis] --> P[Problems,<br/>suggestions] --> V[Verify by replay] --> D[Decide]
```

## 1. Summary

| Area | Result |
|---|---|
| Capture | **Works.** Route patterns and controller method recorded; no search value reached the platform database |
| N+1 detection | **Works** for D1 (19 `visits` queries per request); `pets` N+1 (5) below threshold 10, as designed |
| Full-scan detection | **Works** for D2 (`visits`, 901,592 rows), the natural `owners` prefix search, and D3 |
| Suggestions | Correct (`text_pattern_ops`, `visits(pet_id)`; none for D3's `LIKE '%v%'`); duplicated per statement form (up to 4×) |
| Verification | **Works** where replayable: two index fixes **IMPROVES** (7.9×, 35.9×, Seq → Index Scan); 3 of 7 REFUSED (Hibernate 7 shapes); 2 INCONCLUSIVE at 10-20 runs, IMPROVES at 30-40 |
| Decision | **Works** |
| N+1 suggestion | **Broken**: answers 500 (E2E-1), could not be verified |

**Defects found: 1 critical, 2 major (replay coverage), 4 minor.** Details in section 6.

## 2. Setup

| Item | Value |
|---|---|
| Machine | Apple M4, macOS 26.6.2, colima 0.10.3, Docker Engine 29.5.2 |
| Platform | branch `feat/self-hosted-ci-runner` at `00b68ef`; `qopt-api`, `qopt-ingest`, `qopt-worker` run from the IDE on Java 25.0.5.1; PostgreSQL, Kafka, Redis and Keycloak from `docker-compose.yml`; `qopt-web` with Vite in stack mode on port 5174 |
| Application | Spring PetClinic `main` at `500158f` (Spring Boot 4.1.0, Hibernate ORM 7.4.1.Final), with `qopt-spring-boot4-starter` 0.1.0-SNAPSHOT, on port 9966 |
| Application database | `postgres:18.0` container, schema and data of PetClinic plus `bench/petclinic/scale-data.sql`: 100,010 owners, 299,899 pets, 901,592 visits (the same counts as the spike) |
| Database copies | `pg_dump -Fc` of that database in `docker/snapshots/`: `petclinic-baseline.dump` and `petclinic-d2-no-visits-index.dump` (without `idx_visits_pet_id`), about 10.9 MB each |
| Accounts | `admin@example.org` (ADMINISTRATOR) registers projects and starts analyses; a test account `qa.tester@example.org` (DEVELOPER, TECH_LEAD, DBA) adds database copies, verifies and decides |
| Load | `scripts/load.sh 3`: per round one empty owner search, 21 owner searches by a 3-letter prefix taken from the data, 10 owner pages, the vets page; 96 HTTP requests per run, all answered 200 |

Changes: branch `qopt-e2e-test` of the local PetClinic checkout, one tagged commit per defect (`qopt-e2e-d1` ...).

| Run | Project | Injected change |
|---|---|---|
| Baseline | `PetClinic E2E baseline` (id 1) | none; only the starter and the four `qopt.*` settings (profile `postgres`) |
| D1, N+1 | `PetClinic E2E D1 N+1` (id 2) | `spring.jpa.properties.hibernate.default_batch_fetch_size=16` commented out, so `Pet.visits` (EAGER) is loaded pet by pet |
| D2, missing index | `PetClinic E2E D2 missing index` (id 3) | `idx_visits_pet_id` removed from `schema.sql` and dropped in a separate database `petclinic_d2` |
| D3, unindexable search | `PetClinic E2E D3 contains search` (id 4) | `OwnerController` calls a new `findByLastNameContaining` instead of `findByLastNameStartingWith` |

Steps per run through the UI (`scripts/qa.mjs`, Playwright); the analysis is started by `POST /projects/{id}/analyses`
from the signed-in page (no button).

## 3. Capture

![Project registered, key shown once (key and settings blurred in the screenshot)](screenshots/00-register.png)

| Check | Result |
|---|---|
| Connection state | WAITING → RECEIVING after the first batch (378 queries, 3 endpoints); no collector warnings |
| Endpoints | route patterns: `GET /owners`, `GET /owners/{ownerId}`, `GET /vets.html` |
| Requests recorded | 94 of 96; the 2 missing are cached `GET /vets.html` (no SQL) |
| Privacy | none of the 20 search prefixes in a dump of the platform database |
| Batch fetching | 378 statements (baseline) vs 2,079 (D1) for the same load |

![Connection state RECEIVING](screenshots/21-d1-02-connection.png)

## 4. Detection and suggestions

| Run | Expected | Reported problems | Suggestions |
|---|---|---|---|
| Baseline | natural full scan of `owners` for the prefix search (spike finding 2); no N+1 because of batch fetching | 2 × Full scan of owners (page query and count query), about 100,010 rows | 2 × `CREATE INDEX ... owners (last_name text_pattern_ops)` |
| D1 | N+1 on `visits` | N+1 "Repeated queries on visits", 19 per request (median 16, 76 affected requests), 1,172 calls; plus the 2 owner scans | ORM fix (batch size 32, `default_batch_fetch_size`, join fetch) and the 2 owner indexes |
| D2 | full scan of `visits` | 4 × Full scan of visits, about 901,592 rows (2 statement forms, `pet_id = ?` and `pet_id = any (?)`, on 2 endpoints), plus the 2 owner scans | 4 × `CREATE INDEX ... visits (pet_id)`, 2 owner indexes |
| D3 | full scan of `owners` that no btree index can fix | 2 × Full scan of owners | none ("No suggestion could be generated ... no rule matches this query") |

Not reported, as designed: `pets` N+1 in D1 (≤ 5 per request, threshold 10; spike finding 1).

![Baseline: natural full scan with the text_pattern_ops index suggestion](screenshots/10-baseline-04-problem-1.png)

![D1: the injected N+1 is detected with its place in code](screenshots/21-d1-03-problems.png)

![D2: full scans of visits on both endpoints](screenshots/31-d2-03-problems.png)

![D2: detail of a visits scan](screenshots/31-d2-04-problem-1.png)

![D3: full scan without a suggestion](screenshots/41-d3-04-problem-1.png)

## 5. Verification and decision

| # | Suggestion | Runs per variant | Status, verdict | Median before → after | Ratio (95 % interval) | Baseline variation | Duration |
|---|---|---|---|---|---|---|---|
| 1 | Baseline, owners index (page query) | 10 | REFUSED: `LIKE` pattern with a leading wildcard | - | - | - | 3 s |
| 2 | D1, owners index (page query) | 10 | REFUSED: `FETCH FIRST` value with no column to sample from | - | - | - | 3 s |
| 3 | D1, owners index (count query) | 10 | DONE, **INCONCLUSIVE** | 587.4 → 67.3 ms | 0.129 (0.103-0.161) | 14.0 % (limit 10 %) | 12 s |
| 4 | same, "Verify again with more runs" | 30 | DONE, **IMPROVES**, then **Accepted** | 426.1 → 54.2 ms | 0.131 (0.123-0.139) | 8.8 % | 20 s |
| 5 | D2, visits index (`pet_id = ?`) | 20 | DONE, **INCONCLUSIVE** | 2,146.7 → 55.6 ms | 0.031 (0.026-0.038) | 11.0 % | 53 s |
| 6 | D2, visits index (`pet_id = any (?)`) | 20 | REFUSED: placeholder in `= any (?)` cannot be inferred | - | - | - | 3 s |
| 7 | same as 5 | 40 | DONE, **IMPROVES** (left undecided for the owner to try) | 1,835.3 → 51.2 ms | 0.028 (0.027-0.028) | 3.2 % | 84 s |
| - | D1, N+1 fix | - | cannot be started: the form and `POST /suggestions/3/verifications` answer 500 (E2E-1) | - | - | - | - |

- Both replayable index fixes confirmed with a large effect and Seq → Index Scan; no wrong verdict.
- The gate worked as ADR 0006 intends: baseline variation > 10 % on a laptop kept the verdict INCONCLUSIVE; more runs
  gave IMPROVES. Whether 10 % suits the VM is for Exp.2.
- A refused run ends in seconds with its reason; nothing stays queued.

![Verification form](screenshots/34-d2-verify-12-40runs-a-form.png)

![D2 index: IMPROVES, 35.9x faster](screenshots/34-d2-verify-12-40runs-c-result.png)

![Plans before (Seq Scan on visits) and after (Index Scan on qopt_visits_pet_id_idx)](screenshots/94-walk-d2-plans.png)

![Conditions of the run (copy, seeds, limits, image)](screenshots/95-walk-d2-conditions.png)

![D1 owners count index: INCONCLUSIVE with 10 runs](screenshots/24-d1-verify-count-index-c-result.png)

![Accepted after IMPROVES with 30 runs](screenshots/26-d1-accept-b-decided.png)

![Refused: = any (?) cannot be replayed](screenshots/33-d2-verify-8-c-result.png)

## 6. Defects and observations

| Id | Severity | What | Evidence | Suggested fix |
|---|---|---|---|---|
| E2E-1 | **Critical** | Worker writes `orm_changes` as `[{kind, text}]`; API expects `[{type, target, snippet}]` → 500 on problem, suggestion and verification endpoints for every N+1. Demo data use the documented shape, so no test failed | reference `F9E2-C033` | worker writes the documented shape; test reading a worker-written N+1 through the API |
| E2E-2 | Major | Replay refuses Hibernate 7's `fetch first ? rows only` and `= any (?)`: blocks every paged list and batch-fetch fix | verifications 2, 6 | synthesize the limit; expand `= any (?)` with sampled keys |
| E2E-3 | Major | Parameter shape from the latest execution only: an empty last search (`LIKE '%'`) refuses the suggestion; result depends on request order | verifications 1 vs 3-4 | use the most frequent shape; report the skipped share |
| E2E-4 | Minor | Failed load leaves an empty pane / Verify page without error or reference | `21-d1-04-problem-2`, `22-d1-verify-page` | error state with `reference` |
| E2E-5 | Minor | Result header says "Workload: **null**" | every result | render the label |
| E2E-6 | Minor | Same index suggested once per statement form and endpoint (4× in D2) | D2 list | group by DDL |
| E2E-7 | Minor | Texts: D3 mentions a plan not shown; breadcrumb "the application"; speedup of medians (7.9×) beside an interval of geometric means (7.6×) | screenshots | fix texts; name the ratio |

Not defects: only administrators and the script client may start an analysis (automatic analysis runs at most every
5 minutes); a first state-changing call without `XSRF-TOKEN` answers 403 without naming CSRF (scripts only); the left
navigation ends at the viewport in full-page screenshots.

### Status of the fixes
| Defect | Fixed by | State |
|---|---|---|
| E2E-1 | PR 224, ADR 0033, migration V19 | merged |
| E2E-2 | PR 225, ADR 0005 amendment | merged |
| E2E-3 | PR 226, ADR 0012 amendment | merged |
| E2E-4, E2E-5, E2E-7 | PR 227 | merged |
| E2E-6 | PR 228, ADR 0034, migration V20, API contract 0.5.0 | merged |

Checking the fixes: [manual-check-2026-11-30.md](manual-check-2026-11-30.md); retested in cycle 2 ([qa/05](../qa/05-execution-report.md) §6).

## 7. Videos

Not committed (~11 MB); in the owner's `private/e2e-petclinic-2026-11-27/videos/` with all 75 raw screenshots.

| File | Content |
|---|---|
| `v0-walkthrough.webm` | projects → D1 problems → D2 problems and detail → suggestions → verifications → result with plans and conditions |
| `v1-baseline-verify-index.webm` | verification refused (leading wildcard, E2E-3) |
| `v2-d1-verify-index.webm` | verification refused (`FETCH FIRST`, E2E-2) |
| `v3-d1-verify-count-index.webm` | verification INCONCLUSIVE with 10 runs |
| `v4-d2-verify-visits-index.webm` | form, running, result of the D2 index with 20 runs |

## 8. Rerun

```bash
# from the repository root, with the local stack and the three services running (docs/run-locally.md)
export PETCLINIC_DIR=../spring-petclinic                    # branch qopt-e2e-test, tag of the defect checked out
(cd "$PETCLINIC_DIR" && ./mvnw -q package -DskipTests -Dcheckstyle.skip -Dspring-javaformat.skip=true)
node docs/testing/e2e-petclinic-2026-11-27/scripts/qa.mjs register "PetClinic E2E rerun" > project.json
docs/testing/e2e-petclinic-2026-11-27/scripts/run-petclinic.sh project.json petclinic.log &
docs/testing/e2e-petclinic-2026-11-27/scripts/load.sh 3
docker exec petclinic-pg pg_dump -U petclinic -Fc petclinic > docker/snapshots/petclinic-rerun.dump
QA_USER=tester node docs/testing/e2e-petclinic-2026-11-27/scripts/qa.mjs addSnapshot <id> petclinic-rerun.dump rerun
node docs/testing/e2e-petclinic-2026-11-27/scripts/qa.mjs analyse <id>
QA_USER=tester node docs/testing/e2e-petclinic-2026-11-27/scripts/qa.mjs tour <id> rerun
QA_USER=tester node docs/testing/e2e-petclinic-2026-11-27/scripts/qa.mjs verify <id> <suggestionId> rerun-verify last 30
```

`qa.mjs` reads passwords from `private/`, writes screenshots to `shots/` (`SHOTS`) and videos when `VIDEO_NAME` is set. PetClinic database: container `petclinic-pg` with the scaled data.
