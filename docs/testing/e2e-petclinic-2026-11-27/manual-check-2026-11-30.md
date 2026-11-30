# Manual check of the E2E fixes (E2E-1 to E2E-5, E2E-7)

State of the local stack on 2026-11-30:

- the IntelliJ services run `fix/ui-error-state-and-texts` (PR 227, now in `main`);
- the database `qopt` is at **V19**;
- the SPA runs on http://localhost:5173.

So E2E-1 to E2E-5 and E2E-7 can be checked right away (section 3). Only E2E-6 needs the update in sections 1 and 2.

## 1. Update the code
PR 227 (E2E-4, E2E-5, E2E-7) is merged, so `main` contains E2E-1 to E2E-5 and E2E-7. To check E2E-6 as well, use the
branch of PR 228 (`fix/one-recommendation-per-index`, migration V20); it is based on current `main`.

```bash
cd ~/Projects/sdc/bsc-diploma-query-optimizer
git fetch origin && git switch fix/one-recommendation-per-index
./mvnw -q -DskipTests install
```

## 2. Apply V20 and restart
1. Run `qopt-migrate` from IntelliJ (it runs as `app_admin`), or use Docker:
   `docker compose build qopt-migrate && docker compose run --rm qopt-migrate`.
   Check the result:
   `docker exec qopt-postgres-1 sh -c 'psql -U "$POSTGRES_USER" -d qopt -Atc "select version from flyway_schema_history where success order by installed_rank desc limit 1"'` must print `20`.
2. Restart `qopt-api`, `qopt-ingest` and `qopt-worker` in IntelliJ.
3. Vite on 5173 reloads by itself after the branch switch. If it does not, restart `npm run dev:stack` in `qopt-web`.

Sign in as `qa.tester@example.org`, with the password from `private/qa-tester-password.txt` (Developer, Tech lead, DBA). The other accounts are listed in the run guide.

## 3. What to check

| Defect | Where | Expected |
|---|---|---|
| E2E-1 | `GET http://localhost:8080/api/v1/problems/3` and `/api/v1/suggestions/3` (browser, signed in) | 200 instead of 500. The suggestion's `change` and `diff` are code (`@BatchSize(size = 32)` etc.), not prose |
| E2E-1 | UI: Projects > "PetClinic E2E D1 N+1" (id 2) > Problems > the N+1 problem (id 3) | The pane shows the suggestion "Fix repeated queries"; Verify opens the form. A verification of the N+1 suggestion is still refused ("replays index suggestions only"). That is planned item T1, not a defect of this fix |
| E2E-2 | Project 1 "PetClinic E2E baseline", suggestion 1 (`owners.last_name text_pattern_ops`): Verify, 10 runs | The run is not REFUSED for `fetch first ?` (verifications 1, 2 and 6 were refused before) |
| E2E-3 | The same verification | The stored evidence has `shapes` (executions with the chosen shapes out of all recorded executions) |
| E2E-4 | Stop `qopt-api` for a moment, or open `/projects/2/problems/999999` | Pane and Verify page show an error banner with "Try again"; on a 5xx the text contains `reference: XXXX-XXXX`. They are no longer empty |
| E2E-5 | Any finished result, e.g. `/projects/3/verifications/7` | Header: "Workload: recorded requests of the query on database copy ...", not "null" |
| E2E-7 | Project 4 "PetClinic E2E D3 contains search", any problem | I-05 ends with "The query is shown above." and no longer mentions a plan |
| E2E-7 | `/projects/3/verifications/7` | "Speedup (geometric mean)" equals 1 / ratio, the same value as the Speedup column of the Suggestions list |
| E2E-7 | Register a new project | The breadcrumb never shows "the application" |

## 4. E2E-6 (PR 228): what V20 does to the local data
Duplicate index suggestions in the current database (the same DDL, one recommendation per problem):

| Project | Recommendations | Index | Note |
|---|---|---|---|
| 1 | 1, 2 | `owners (last_name text_pattern_ops)` | |
| 2 | 5, 6 | same | 6 is ACCEPTED, 5 is still UNVERIFIED: the inconsistency E2E-6 describes |
| 3 | 7, 8, 11, 12 | `visits (pet_id)` | 12 VERIFIED (verification 7 IMPROVES), 7, 8 and 11 UNVERIFIED |
| 3 | 9, 10 | `owners (last_name text_pattern_ops)` | |

Expected after V20:
- **Project 2.** Suggestion 6 (ACCEPTED) stays. 5 gets `mergedIntoId = 6`, and its problem is linked to 6.
- **Project 3.** Suggestion 12 (VERIFIED) stays; 7, 8 and 11 are merged into it. 9 and 10 become one owner index.
- **Project 1.** Suggestions 1 and 2 become one.

What to check:
- The Suggestions list shows each index once, with "and N more" next to the problem.
- Every full-scan problem of project 3 shows the same `visits (pet_id)` card with "Also addresses N other problems".
- `/projects/2/verifications/2` (merged suggestion 5) shows I-12 and "Open the current suggestion" instead of the decision panel.
- A new analysis run (rerun D2) creates one index suggestion per DDL, not one per statement.
