# Manual end-to-end test on Spring PetClinic (2026-11-27)

Exploratory system test of the whole platform with a real application. Spring PetClinic on PostgreSQL was connected
through the collector. Three defects were injected one at a time (plus a baseline run). For each run the test followed
the full path through the web interface: queries are captured, the analysis detects problems, the platform suggests
fixes, the fixes are verified by replay on a database copy, and a decision is recorded.

This is a test report, not an experiment of the thesis: one machine, one data set, single runs. The timings show
that the mechanism works; they are not measurements of an effect (Exp.1 and Exp.2 in `docs/experiments/` are the place
for those).

## 1. Summary

| Area | Result |
|---|---|
| Capture (collector, ingest) | **Works.** All runs were received, with route patterns and the controller method as place in code. No search value reached the platform database. |
| Detection: N+1 | **Works** for the injected defect (D1: 19 repeated `visits` queries per request). The smaller `pets` N+1 (5 per page) is not reported, as designed (threshold 10). |
| Detection: full table scan | **Works** for the injected missing index (D2, `visits`, 901,592 rows), for the natural prefix search on `owners`, and for the injected `LIKE '%value%'` (D3). |
| Suggestions | Index suggestions are correct (`text_pattern_ops` for the prefix search, `visits(pet_id)` for D2). For D3 no index is suggested, which is correct, because a btree index cannot serve `LIKE '%value%'`. The same index is suggested once per statement form (up to 4 times). |
| Verification (replay) | **Works** where the statement can be replayed: the two index fixes ended with **IMPROVES**, 7.9× and 35.9× faster, and with plan change Seq Scan → Index Scan. 3 of 7 verification runs were **REFUSED** because of statement shapes that Hibernate 7 produces; 2 runs were INCONCLUSIVE with 10 or 20 runs and IMPROVES with 30 or 40 runs. |
| Decision | **Works** (Accept with history and toast). |
| N+1 suggestion | **Broken**: every problem and suggestion with a worker-generated N+1 fix answers 500 (defect E2E-1). The N+1 fix could not be shown or verified. |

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

The application changes are on the branch `qopt-e2e-test` of the local PetClinic checkout. Each defect is one commit,
tagged `qopt-e2e-baseline`, `qopt-e2e-d1`, `qopt-e2e-d2` and `qopt-e2e-d3`.

| Run | Project | Injected change |
|---|---|---|
| Baseline | `PetClinic E2E baseline` (id 1) | none; only the starter and the four `qopt.*` settings (profile `postgres`) |
| D1, N+1 | `PetClinic E2E D1 N+1` (id 2) | `spring.jpa.properties.hibernate.default_batch_fetch_size=16` commented out, so `Pet.visits` (EAGER) is loaded pet by pet |
| D2, missing index | `PetClinic E2E D2 missing index` (id 3) | `idx_visits_pet_id` removed from `schema.sql` and dropped in a separate database `petclinic_d2` |
| D3, unindexable search | `PetClinic E2E D3 contains search` (id 4) | `OwnerController` calls a new `findByLastNameContaining` instead of `findByLastNameStartingWith` |

Steps per run, all through the web interface (`scripts/qa.mjs`, Playwright): register the project and copy the key →
start PetClinic with the key → send the load → add the database copy (DBA) → start an analysis (administrator; the
UI has no button, the script calls `POST /projects/{id}/analyses` from the signed-in page as the contract allows) →
open Problems, every problem, Suggestions and Verifications → verify suggestions → decide.

## 3. Capture

![Project registered, key shown once (key and settings blurred in the screenshot)](screenshots/00-register.png)

- The project page switched from WAITING to RECEIVING after the first batch (`queries 378`, `endpoints 3` in the
  baseline). The collector logged `qopt collector enabled` at start-up and nothing else, including no warnings.
- Endpoints are stored as route patterns: `GET /owners`, `GET /owners/{ownerId}`, `GET /vets.html`.
- 94 of the 96 requests are recorded per run. The two missing ones are `GET /vets.html` in rounds 2 and 3: PetClinic
  caches the vets list, so these requests run no SQL. This is the expected result, not a loss.
- Privacy: a data-only dump of the platform database contains none of the 20 search prefixes that were sent.
- Batch fetching changes the statement count a lot: 378 statements in the baseline, 2,079 with D1, for the same load.

![Connection state RECEIVING](screenshots/21-d1-02-connection.png)

## 4. Detection and suggestions

| Run | Expected | Reported problems | Suggestions |
|---|---|---|---|
| Baseline | natural full scan of `owners` for the prefix search (spike finding 2); no N+1 because of batch fetching | 2 × Full scan of owners (page query and count query), about 100,010 rows | 2 × `CREATE INDEX ... owners (last_name text_pattern_ops)` |
| D1 | N+1 on `visits` | N+1 "Repeated queries on visits", 19 per request (median 16, 76 affected requests), 1,172 calls; plus the 2 owner scans | ORM fix (batch size 32, `default_batch_fetch_size`, join fetch) and the 2 owner indexes |
| D2 | full scan of `visits` | 4 × Full scan of visits, about 901,592 rows (2 statement forms, `pet_id = ?` and `pet_id = any (?)`, on 2 endpoints), plus the 2 owner scans | 4 × `CREATE INDEX ... visits (pet_id)`, 2 owner indexes |
| D3 | full scan of `owners` that no btree index can fix | 2 × Full scan of owners | none ("No suggestion could be generated ... no rule matches this query") |

Not reported, as designed: the `pets` N+1 in D1 (at most 5 per request because of the page size, below the threshold
of 10). This is the known detector miss of the spike (`bench/petclinic/README.md`, finding 1).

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

How to read this:
- Both index fixes that could be replayed were confirmed with a large effect and a plan change from Seq Scan to
  Index Scan (screenshot below). None of the runs gave a wrong verdict.
- The gate behaved as ADR 0006 intends: with 10 or 20 runs on a laptop the baseline variation was above 10 %, so the
  verdict stayed INCONCLUSIVE although the interval was far below the neutral zone. More runs reduced the variation
  and gave IMPROVES. Whether 10 % is too strict for a laptop and fine for the VM is a question for Exp.2, not for this
  test.
- A refused run ends in seconds and shows its reason in the interface; nothing stays queued.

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
| E2E-1 | **Critical** | Every N+1 fix written by the worker breaks the API. `qopt-worker` stores `orm_fix_recommendation.orm_changes` as `[{"kind", "text"}]`, but `qopt-api` (`OrmChange(type, target, snippet)`) and the data dictionary expect `[{type, target, snippet}]`. Jackson fails with `UnrecognizedPropertyException: Unrecognized field "kind"`. As a result, `GET /problems/{id}`, `GET /suggestions/{id}`, `GET /suggestions/{id}/verification-options` and `POST /suggestions/{id}/verifications` answer 500 for every detected N+1. The demo data use the documented shape, which is why no test failed. | stack trace of reference `F9E2-C033` (`SuggestionSearchImpl.findRowsOfProblem`); `select orm_changes from orm_fix_recommendation` | make the worker write the documented shape (`NPlusOneAdvisor.OrmChange`, `AnalysisRepository`); add a test that reads a worker-written N+1 recommendation through `qopt-api` (for example in the system test) |
| E2E-2 | Major | Replay refuses statements that Hibernate 7 generates for every paged query: `fetch first ? rows only` (the row limit is a bind parameter), and `pet_id = any (?)` (batch fetching with an array parameter). On Spring Boot 4 this blocks the page query of every list and every batch-fetch fix. | verifications 2 and 6 | synthesize the `FETCH FIRST`/`LIMIT` value from the recorded page size or a fixed default; expand `= any (?)` like `IN (?, ...)` with an array of sampled keys |
| E2E-3 | Major | The parameter shape comes from the latest recorded execution only. If the last owner search was empty (`LIKE '%'`), the whole suggestion is refused, although most recorded executions were prefix searches. Whether verification works therefore depends on the order of requests. | verification 1 (the load ended with the empty search); in D1, with the empty search moved to the start of each round, the count query with the same `LIKE` parameter was replayed (verifications 3 and 4) | pick a replayable execution (for example the most frequent shape) or several executions, and report the share that was skipped |
| E2E-4 | Minor | When a problem or suggestion request fails, the problem pane stays empty and the Verify page shows only the heading. The user gets no error message and no reference. | screenshots `21-d1-04-problem-2`, `22-d1-verify-page` | show the error state with the `reference`, as the other pages do |
| E2E-5 | Minor | The verification result header says "Workload: **null** on database copy ...". | every result screenshot | render the workload label (or its id) |
| E2E-6 | Minor | The same index is offered as separate suggestions for every statement form and endpoint (4 identical `visits(pet_id)` suggestions in D2, 2 identical owner indexes in every run), and each must be verified and decided on its own. | D2 suggestions list | group suggestions by DDL, or link duplicates |
| E2E-7 | Minor | Texts: the D3 pane says "The query and its execution plan are shown above", but no plan is shown; the breadcrumb on the connection page after registration reads "the application › Project settings"; the speedup ("7.9x faster") is the ratio of medians, while the interval refers to the ratio of geometric means (0.131, that is 7.6x). | screenshots | adjust the texts; state which ratio the speedup is |

Observations that are not defects:
- `POST /projects/{id}/analyses` is allowed only for administrators and the script client (contract), so a developer
  cannot start an analysis from the interface. The automatic analysis runs after a batch at most every 5 minutes. In
  this test it ran once before the database copy was registered, and its full-scan step was correctly SKIPPED.
- A first state-changing call from a new browser context without the `XSRF-TOKEN` cookie answers `403 FORBIDDEN`
  (the code does not say that CSRF is the cause). The SPA never hits this, but scripts do.
- In full-page screenshots the left navigation ends at the viewport height (cosmetic).

### Status of the fixes (2026-11-30)
| Defect | Fixed by | State |
|---|---|---|
| E2E-1 | PR 224, ADR 0033, migration V19 | merged |
| E2E-2 | PR 225, ADR 0005 amendment | merged |
| E2E-3 | PR 226, ADR 0012 amendment | merged |
| E2E-4, E2E-5, E2E-7 | PR 227 | merged |
| E2E-6 | PR 228, ADR 0034, migration V20, API contract 0.5.0 | open |

The steps for checking the fixes on the local stack are in [manual-check-2026-11-30.md](manual-check-2026-11-30.md).
The fixes were not rerun on the full D1-D3 scenario of this report; that rerun is the owner's manual check.

## 7. Videos

The videos are not committed (about 11 MB); they are in the owner's local folder
`private/e2e-petclinic-2026-11-27/videos/`, together with all 75 raw screenshots:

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

`qa.mjs` signs in through Keycloak with the passwords in `private/` (git-ignored) and writes screenshots to `shots/`
(`SHOTS` overrides it) and videos to `videos/` when `VIDEO_NAME` is set. The PetClinic database is the container
`petclinic-pg` (`postgres:18.0`, port 5432) with the scaled data (section 2).
