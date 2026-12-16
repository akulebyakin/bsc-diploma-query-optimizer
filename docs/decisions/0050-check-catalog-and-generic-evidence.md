# ADR 0050: Check catalog with pluggable checks and generic evidence

- Status: proposed (coding role; the owner reviews it with the pull request)
- Date: 2026-12-16
- Amends ADR 0007 (detection scope) and the evidence model of V8 (`n_plus_one_evidence`, `full_scan_evidence`).

## Context
The worker has two detectors (US2.1 N+1, US2.2 full scan). Each has its own record in `Problem`, its own evidence
table, its own JPA entity and DTO in `qopt-api`, its own schema in `docs/api/openapi.yaml` and its own component in
`qopt-web`. Adding a third detector this way touches about 70 files (counted with `grep` on 2026-12-16). The owner
asked for more checks and for "a clear system for adding them" ([docs/checks/README.md](../checks/README.md) lists
18 candidates, 7 for the first batch).

## Options
| Criterion | A. One evidence table and DTO per check (as today) | B. Generic facts (`problem_fact` rows) for new checks | C. One `jsonb` evidence column |
|---|---|---|---|
| Files per new check | ~15-20 (migration, entity, DTO, contract, SPA component, tests) | ~5 (check class, reference row, label, prompt line, tests) | ~5 |
| Third normal form (database criterion) | yes | yes: one row per fact, typed by name | no: a document in a column |
| Typed for the SPA | yes | name + value + unit; the SPA shows a list | as B, untyped |
| Queries over evidence (e.g. "all duplicate indexes on table X") | SQL on columns | SQL on `name`/`value` | `jsonb` operators |
| Existing N+1 and full-scan screens | unchanged | unchanged | unchanged |

## Decision
Option B.
- **Worker:** three interfaces in `qopt-worker/.../analysis/checks/`: `RequestCheck` (sees the statements of one
  request, like `NPlusOneDetector`), `PlanCheck` (sees one SELECT fingerprint, its generic plan and the catalog),
  `CatalogCheck` (sees the analysis copy once per run). Each returns `CheckFinding(type, endpoint, fingerprint, sql,
  calls, durationNanos, location, facts, recommendation)`. `AnalysisService` runs every registered check; a check
  that throws is logged and skipped, the run goes on (same rule as a failed `EXPLAIN`).
- **Database:** migration V24 adds the problem types of batch 1 to `problem_type` and a table `problem_fact
  (problem_id, analysis_run_id, position, name, value, unit)`, evidence like `full_scan_evidence`: `svc_worker`
  `SELECT, INSERT`, `svc_api` `SELECT`, no `UPDATE`/`DELETE`. A recommendation of a new check is a
  `QUERY_REWRITE` or a new kind `CONFIG_CHANGE` with its text in `summary` and, where there is one, SQL in
  `after_sql_template`.
- **API and SPA:** `ProblemDetail` gets `facts: [{name, value, unit}]`, present for every type (the N+1 and full-scan
  fields stay). The SPA shows facts as a definition list; a type has a label and nothing else of its own.
- **Assistant:** `get_problem` returns the facts; the prompt library has one line per type (rule, fix, whether the
  replay can measure it). No new tool per check.
- N+1 and full scan stay as they are; moving them to facts is not worth the risk before the defense.

## Consequences
- A new check is a class, a reference row, a label, a prompt line and tests (checklist in `docs/checks/README.md`
  section 5). Exp.1 can count precision and recall per check id.
- Facts are strings with a unit; numbers are formatted by the worker. Sorting by a fact needs a cast.
- A problem still needs a fingerprint (V8 `NOT NULL`). A catalog finding (duplicate index) is attached to an observed
  statement on the table; the facts name the index.
- Checks whose fix the replay cannot measure (writes, configuration) are shown as "not verifiable by replay" and are
  not counted in KPI2/KPI3; they count in KPI1 only.
