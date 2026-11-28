# ADR 0033: The ORM change of an N+1 fix is part of the shared data contract

- Status: accepted (coding role, task E2E-1 from the owner, 2026-11-28; the owner reviews it with the pull request)
- Date: 2026-11-28
- Amends: ADR 0029 (a second declaration moves to `qopt-service-commons`)

## Context
The manual end-to-end test on Spring PetClinic (2026-11-27, defect E2E-1) found that every N+1 problem detected by
the analysis answered 500 on `GET /problems/{id}`, `GET /suggestions/{id}`, `GET /suggestions/{id}/verification-options`
and `POST /suggestions/{id}/verifications`. `orm_fix_recommendation.orm_changes` is documented as an array of objects
`{type, target, snippet}` (data dictionary, design section 3), and `qopt-api` reads it that way. `qopt-worker`
declared its own record `OrmChange(kind, text)` and wrote explanatory sentences into `text`. Each service had its own
record for the same JSON column, the same situation ADR 0029 resolved for the statement fingerprint. No test caught
it: the API tests and the demo data write the documented format in SQL, and nothing read a recommendation written by
worker code through `qopt-api`.

Three questions had to be decided: where the element type lives, what happens to rows already written in the old
format (the owner's stack holds problem 3 and suggestion 3 of project 2), and how the contract is tested.

## Options
Rows in the old format:

| Criterion | A. Flyway migration V19 converts the rows | B. `qopt-api` reads both formats |
|---|---|---|
| Formats in the database afterwards | One, the documented one | Two, for as long as old rows exist |
| Readers that must know the old format | None (migration only) | `qopt-api`, the worker's read model, SQL reports, any later reader |
| Information lost | None: type, target and snippet are rebuilt from columns of the same row (`association`, `batch_size`, `parent_table`, `child_table`), exactly as the corrected worker writes them | None |
| Hides the next drift | No: readers stay strict | Yes: a tolerant reader accepts unknown fields |

Testing the contract between writer and reader:

| Criterion | C. Only the Playwright system test | D. Integration test in `qopt-api` with worker code on its test class path, plus the system test |
|---|---|---|
| Uses the real writer | Yes (worker image) | Yes (worker classes, connected as `qopt_worker`) |
| Runs | Main set of CI only (compose stack, about 4 min) | Every Java integration test run; the system test as before |
| Coupling | None | Test scope only, worker jar without its transitive dependencies |

## Decision
- The element type is `io.github.akulebyakin.qopt.commons.suggestion.OrmChange(type, target, snippet)` with the
  type names as constants; `qopt-worker` writes it and `qopt-api` reads it. Like the fingerprint (ADR 0029), it
  defines the meaning of a stored column, not a decision of one service. The worker's own record is removed, and
  its read model reads the column with `FAIL_ON_UNKNOWN_PROPERTIES`, as `qopt-api` does.
- What the worker writes: `type` is `BATCH_SIZE`, `DEFAULT_BATCH_FETCH_SIZE` or `JOIN_FETCH`; `target` is the
  association as the worker knows it (`pets -> visits.pet_id`; the entity name is not visible in SQL); `snippet` is
  only code that can be pasted (`@BatchSize(size = 32)`,
  `spring.jpa.properties.hibernate.default_batch_fetch_size=32`, `left join fetch pets.visits`), because `qopt-api`
  shows the first snippet as the change and every snippet as an added line of the diff. Where each snippet goes is
  said in the recommendation summary. The JPQL fragment uses the parent table for the alias of the parent entity and
  the child table for its collection; the summary says that names come from tables.
- Option A: migration `V19__orm_changes_documented_format.sql` rewrites the old elements. It adds no object and
  changes no right (checklist of `docs/database/security.md` section 3: nothing to grant, no new table for
  `DatabasePrivilegesIT`), and the structure is unchanged, so `docs/database/sql/` stays as it is.
- Option D: `WorkerWrittenNPlusOneIT` (qopt-api) stores one PetClinic request as `qopt-ingest` stores it, runs the
  worker's `AnalysisService` as `qopt_worker`, and checks that the problem, the suggestion (change and diff made of
  code), the verification options and the start of a verification answer as specified; it also checks that V19
  turns a row in the old format back into what the worker writes. The system test checks the same N+1 suggestion
  through the API and the SPA on the compose stack.

## Consequences
- A change of the element shape changes both services at once and breaks the shared unit test `OrmChangeTest`.
- `qopt-api` has `qopt-worker` as a test-scoped dependency with all transitive dependencies excluded. The production
  artifacts stay independent (ADR 0017); building `qopt-api` with `-am` (for example the image build) now also
  compiles `qopt-worker` and its upstream modules.
- With the old worker jar the new integration test fails with the error of the end-to-end report (500,
  `Unrecognized field "kind"`); checked once while writing it.
- `qopt-service-commons` gains a second data declaration; it holds no logic, so the limit of ADR 0029 ("any further
  logic needs its own ADR") is not touched.
