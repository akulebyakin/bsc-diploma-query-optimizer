# ADR 0035: Replay of N+1 suggestions by the verification job

- Status: accepted (coding role, task T1 of PLAN.md "Next engineering phase", 2026-11-30; the owner reviews it with the
  pull request)
- Date: 2026-11-30
- Amends: ADR 0005 (per-statement latency of N+1 replays), ADR 0012 (the job replays N+1 suggestions)

## Context
The verification job refused every `N_PLUS_ONE_FIX` suggestion ("the verification job replays index suggestions
only", `SnapshotReplayRunner`). The owner's recheck of 2026-11-30 confirmed it on the local stack: the N+1 of PetClinic
is detected and suggested, but its verification ends REFUSED. The central claim of the thesis (a suggestion is
verified by replay, not only proposed) therefore held for index suggestions only.

`qopt-replay` already has `Verifier.verifyNPlusOne` with tests (ADR 0005, amendment of the batch form): it runs the
parent statement, reads the child ids from its result, and sends one child statement per id (before) or one batch
statement with the same ids (after), checking that both variants read the same ids and rows. What was missing is the
mapping from what the worker stores to that call, and four details the stored fix does not answer directly:

1. **Which column of the parent result holds the child id.** The worker stores the child table and the foreign key
   column (`orm_fix_recommendation.child_table`, `fk_column`) and, when known, the parent table; not the referenced
   column. The PetClinic parent statement returns two columns labelled `id` (`p1_0.id` and `t1_0.id` of the joined
   `types`), so a label alone can pick the wrong one.
2. **Which parent statement.** `n_plus_one_evidence.parent_fingerprint_id` names a fingerprint, which groups texts that
   differ only in literals and `IN` list length; the replay needs one text and its parameter shapes.
3. **Which batch form and size.** The stored after-variant is an `IN ({ids})` template; Hibernate 6.6 and 7 send
   `= any (?)` with one array for `@BatchSize` on PostgreSQL (ADR 0005 amendment, defect E2E-2), and `@BatchSize(size =
   n)` limits a batch to `n` ids. `NPlusOneWorkload` sent all ids of a parent execution in one statement.
4. **Which per-statement latency.** ADR 0005 says that replay over a local network hides most of the round-trip cost
   that dominates N+1, and that for N+1 the latency is set explicitly and recorded. `verification_run.latency_ms`
   exists and is shown under "Conditions of the run", but the worker never read it (it used 0).

The UI's "Queries per request" showed the average statements per measured run, which includes the repetitions of the
workload inside a run (in `ReplayIT`, 57 repetitions of a 3-statement workload showed 171). For an N+1 result that number is
the one the developer looks at first.

## Options
Parent key column:

| Criterion | A. Label of the referenced column | B. Table and column from the copy's catalog, matched by result metadata | C. Store the referenced column at analysis time (migration) |
|---|---|---|---|
| Repeated labels (`p1_0.id`, `t1_0.id`) | Takes the first; correct only by column order | Correct: the column of the referenced table | Correct if B is also used at replay |
| Schema changes | None | None | New column, migration, data dictionary |
| Database of record | - | The copy that is replayed | The analysis copy at analysis time; may differ from the replayed copy |
| No foreign key in the copy | Guess | Primary key of the parent table if it has one column, otherwise refused | Same as B |

Batch form:

| Criterion | A. `= any (?)`, as Hibernate sends for `@BatchSize` on PostgreSQL | B. The stored `IN (...)` template as is |
|---|---|---|
| Matches what the suggested change produces | Yes (captured on PetClinic, Hibernate 6.6 and 7) | No: a different statement text, one parameter per id |
| Plan of the after-variant | The one the application will get | May differ (constant list vs. array) |

Latency per statement:

| Criterion | A. Worker default 0, ignore the column (before) | B. API setting for N+1, stored in `latency_ms`, applied by the worker | C. A fixed non-zero default |
|---|---|---|---|
| Recorded condition equals applied condition | No | Yes | Yes |
| Invented number | No | No (default 0) | Yes: no measured network latency of the owner's deployment exists |
| Effect size | Only the round trip to the copy's container | Configurable, reported with every result | Depends on an unmeasured value |

"Queries per request":

| Criterion | A. Average statements per run (before) | B. Statements of one workload execution divided by its parameter sets |
|---|---|---|
| Meaning | Depends on the calibrated repetitions | One parameter set of the replayed (for N+1, the parent) statement stands for one request |
| Index results | 1 x sets x repetitions | 1 |
| Old results without the evidence keys | - | Fall back to A |

## Decision
- **Mapping (`SnapshotReplayRunner`).** For `N_PLUS_ONE_FIX`: child statement = `recommendation.before_sql`; parent
  statement = among the recorded executions of the parent fingerprint of the problem's latest detection, the most
  frequent combination of SQL text and parameter shapes, the newest on a tie (the rule of ADR 0012 amendment for the
  child, defect E2E-3); batch statement = the stored template with `in ({ids})` replaced by `= any (?)` (option A of
  the batch form); batch size = `orm_fix_recommendation.batch_size` (0 when not stored: all ids of a parent execution
  in one statement). Refused with a reason when the worker stored no after-variant (its note is the reason: a row
  limit or another predicate would change the result), when no parent statement was recorded, or when the copy file
  is missing.
- **Parent key (`qopt-replay`, option B).** `NPlusOneChange.ParentKey.foreignKey(childTable, fkColumn, parentTable)` is
  resolved on the before-variant: the column that the single-column foreign key on `childTable.fkColumn` references;
  without one, the single-column primary key of `parentTable`; otherwise refused. The id is read from the first result
  column whose table and column (JDBC `getTableName`, `getColumnName`) are that column. The resolution is a note in the
  evidence.
- **Batches (`qopt-replay`).** `NPlusOneWorkload` sends the ids of one parent execution in consecutive batches of at most
  the batch size, as `@BatchSize(size = n)` does; the ids, their order and the digest are unchanged.
- **Latency (option B).** `qopt-api` stores `qopt.verification.n-plus-one-latency-ms` (environment variable
  `QOPT_VERIFICATION_N_PLUS_ONE_LATENCY_MS`, default 0) in `verification_run.latency_ms` for an N+1 suggestion and 0
  for an index suggestion; the worker applies the stored value. With the default, only the round trip to the copy's
  container counts, which understates the effect for an application whose database is on another host. A non-zero
  value is a model, not a measurement (ADR 0005), and is shown with every result.
- **Evidence.** `batch_form` = `ANY_ARRAY`; `evidence.nPlusOne` = batch form, batch size, latency per statement, how
  many recorded executions had the replayed parent text and shapes, replayed requests, and statements per request on
  each variant.
- **"Queries per request" (option B)** in `GET /verifications/{id}/result`, falling back to the average per run for
  results whose evidence lacks the keys (none written by this worker version). No field changes; the contract text of
  `VariantStats.queriesPerRequest` says what the number is (contract 0.5.1).

## Consequences
- N+1 suggestions get a verdict from the same protocol and statistics as index suggestions (US4.1); the
  recommendation becomes VERIFIED only with that evidence, as before.
- What is measured is the SQL-level equivalent of the fix, not the ORM. Known differences, stated here and in
  `qopt-replay/README.md`: the unit of replay is one parent execution, so a request that runs the parent several times
  (PetClinic's owner list runs the pets statement once per owner) is replayed as several requests; Hibernate may
  collect ids across parent executions into one batch, which the replay does not; JOIN FETCH, the third suggested
  change, is not replayed.
- With latency 0 the effect can be small next to the run-to-run variation. In the first replay of the PetClinic
  pets/visits pair with batches of 2 ids on this container, the verdict was INCONCLUSIVE (ratio 0.86, interval
  0.70-1.05, baseline variation 17.5 %), while the existing case with 0.2 ms per statement gave IMPROVES (ratio 0.73).
  Neither is a result of the thesis: both come from integration tests on a shared container. The owner's rerun of D1
  and Exp. 2 have to report the latency they used.
- Rows written before this change need nothing: the worker reads columns that already exist; no migration.
- Open: a measured latency for the deployment (Exp. 2 or the pilot); replay of JOIN FETCH (one joined parent statement)
  if the evaluation needs it.
