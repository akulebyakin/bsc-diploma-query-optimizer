# ADR 0005: Replay design - workload, snapshot, isolation and measurement protocol

- Status: accepted; amended 2026-11-01 (generic plans for full-scan detection; form of the N+1 after-variant and snapshot server settings; see the amendments at the end)
- Date: 2026-10-28
- Deciders: owner
- Resolves the open question "replay design" of ADR 0002.
- Refines the BA-block wording of US2.2 (execution plans are taken on the snapshot copy, not on the target database); BA text unchanged.

## Context
Verification (US4.1) replays a workload before and after a change on an isolated PostgreSQL copy. Constraints:
- Bind values are masked in the application (ADR 0004), so the platform has no real parameter values.
- An N+1 fix changes the SQL that the ORM emits, so the captured statements cannot be replayed unchanged on the "after" side.
- One developer, a laptop, Docker, no paid cloud (A4); measurement noise is high (R3).

## Options

### Workload capture
| Criterion | A. Trace replay (captured statements of a window, original order) | B. Scripted SQL scenario per application | C. HTTP replay against the application (before/after builds) |
|---|---|---|---|
| Fidelity | Real statement mix and frequencies | Low, author bias | Highest (includes ORM behaviour) |
| Effort | Medium | Low per app, does not scale | High: patched application, application container |
| Privacy | Good (value shapes only) | Good | Good |
| N+1 fix | Before side captured; after side as equivalent SQL | Yes | True fix |

### Snapshot and isolation
| Criterion | A. `pg_restore` per run | B. One container per job, restore once into a template database, `CREATE DATABASE ... TEMPLATE` per variant | C. Docker volume or image per snapshot |
|---|---|---|---|
| Isolation | Full | New container per job; separate database per variant | Full |
| Speed for 1 GB | Slow | Fast file copy | Fast after build |
| Complexity | Low | Low | Medium, Docker-specific |

## Decision
Workload option A, snapshot option B, with the following protocol.

**Workload.** The replayed workload is focused on the recommendation: statements of the capture window that touch the affected tables, in captured order. The MVP replays SELECT statements only; write statements (index write overhead, US4.4) are Should.

**Parameters.** Values are synthesized from the snapshot with a fixed seed, guided by the value shape sent by the starter (e.g. `col = ?` gets values sampled from that column; a shape with a trailing `%` gets a prefix of an existing value plus `%`).

**N+1 after-variant.** Generated as the SQL the proposed ORM change would emit: a batch fetch `... WHERE fk IN (?, ..., ?)` (as with `@BatchSize` or `hibernate.default_batch_fetch_size`) or the `JOIN FETCH` statement.

**N+1 parameters.** Child statement parameters are not sampled independently. Within each run the parent statement is executed first and the child parameters (e.g. `pet_id`) are taken from its result, as the ORM does. The before-variant issues one child statement per parent row with these ids; the `IN (...)` after-variant uses exactly the same ids. Both variants therefore read the same rows.

**Snapshot.** A `pg_dump -Fc` file registered per project. A registered snapshot is required before analysis: execution plans for full-scan detection (US2.2) are obtained with `EXPLAIN (FORMAT JSON)` on a copy restored from the snapshot. The platform never connects to the target database.

**Isolation.** One new PostgreSQL container per verification job, restored once into a template database; each variant gets its own database cloned from the template. `ANALYZE` after restore and after applying the change. Each measured run executes inside `BEGIN ... ROLLBACK`.

**Measurement protocol.**
- Container resources fixed and recorded (default `--cpus=2 --memory=2g`), fixed PostgreSQL settings (`jit=off`, autovacuum off during measurement, explicit `shared_buffers`), image pinned by digest.
- Warm-up: 3 discarded runs per variant. Measured: n >= 10 runs per variant (configurable, lower values rejected).
- Before and after runs are interleaved; the order is randomized with a fixed, recorded seed.
- One run = client-side wall time of the focused workload over JDBC. If a run is shorter than about 50 ms, the workload is repeated inside the run.
- For every run the number of statements (= round trips) is recorded.
- A configurable fixed per-statement latency (default 0 ms) is added on the client side. Replay over loopback hides most of the round-trip cost that dominates N+1 in real deployments; for N+1 verification the latency is set explicitly and recorded with the result.
- Stored evidence: all raw run times, statement counts, latency setting, seeds, container limits, image digest, snapshot hash.

## Consequences
- Verdicts measure database execution plus round trips on a copy; they are evidence, not a guarantee for production (R2).
- Limitations to state in the thesis:
  - Synthetic parameters may differ from the production distribution of values and selectivity.
  - The N+1 after-variant is an SQL-level equivalent; Hibernate hydration and the exact SQL of the real fix are not measured. HTTP-level replay (option C) is future work.
  - N+1 child ids come from the parent result on the snapshot, so the number of child statements per run follows the snapshot data (and the synthesized parent parameters), not the counts captured in the application. Repeat counts in verification can differ from those reported by detection; both are stored.
  - The added per-statement latency is a model of network cost, not a measurement; its value changes the N+1 effect size and is reported with every N+1 verdict.
  - Runs are rolled back, so commit cost is not measured; SELECT-only replay ignores write overhead of indexes in the MVP.
  - A laptop with Docker is noisy; many verdicts may be `inconclusive` (see ADR 0006).
- A project without a registered snapshot cannot be analyzed for full scans or verified.

## Amendment 2026-11-01: generic plans for detection
*Amended by ADR 0105: PostgreSQL 12 to 15 give the same plan through a prepared statement.*

Full-scan detection (US2.2) does not synthesize parameter values. It plans each captured SELECT statement on the analysis copy with `EXPLAIN (GENERIC_PLAN, VERBOSE, FORMAT JSON)` (PostgreSQL 16 or later), with the `?` placeholders written as `$1..$n`; the planner then uses default selectivities instead of values. Reasons: detection needs only the plan shape, and a generic plan needs no values, so it is cheaper and does not depend on the parameter synthesizer.

Two planning aids replace a placeholder by a constant:
- A parameter whose captured value shapes include a prefix pattern (trailing `%`, no leading `%`) is planned with the representative constant `'a%'`. With a parameter, PostgreSQL cannot derive the index range of a `LIKE`, so the plan would stay a sequential scan even with a suitable `text_pattern_ops` index (checked on `postgres:18.0`), and a re-analysis after the index is applied would still report the scan. The constant is a planning aid, not a measured or synthesized value.
- An `ESCAPE ?` placeholder (Hibernate's `escape '\'`, masked by the collector) is planned with the backslash, so that the pattern stays a constant.

Verification (US4.1) is unchanged and still replays with values synthesized from the snapshot; whether an index helps the workload (e.g. a mix of selective prefixes and empty searches) is decided there. In the MVP the analysis copy is configured by `qopt.analysis.*` and must be restored from a snapshot; wave 3 replaces this with the snapshot restore of `qopt-replay`.

## Amendment 2026-11-01: form of the N+1 after-variant, snapshot server settings
Recorded while implementing `qopt-replay` (PLAN.md Phase 2a step 9). The decision above is unchanged otherwise.

**N+1 after-variant.** The decision named `... WHERE fk IN (?, ..., ?)` as the batch-fetch SQL. On the pinned PetClinic (`66747e34`, Hibernate ORM 6.6.29.Final, PostgreSQL 18.0) with `@BatchSize(size = 20)` on `Pet.visits` (`bench/petclinic/batchsize-visits.patch`, `bench/petclinic/batchsize-check.sh`), Hibernate emits one statement with a single array parameter instead:

```
select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id = any (?) order by v1_0.visit_date
binding parameter (1:ARRAY) <- [[76702, 76699, 76700, 76701]]
```

Report: `bench/petclinic/results/batchsize-20261101-224050.txt`. `GET /owners?lastName=Abc` issued 12 statements (21 without the fix, `bench/petclinic/README.md`). There was one batch per owner, holding that owner's pet ids, and the array was not padded to the batch size. Therefore:
- The default after-variant is `fk = any (?)` with the child ids bound as one SQL array (`BatchForm.ANY_ARRAY`).
- `IN (?, ..., ?)` stays available as an option (`BatchForm.IN_LIST`).
- Both forms read the same ids; this is checked per verification.
- The `JOIN FETCH` form is not implemented in the MVP.

**Snapshot server settings.** Besides `jit=off`, autovacuum off and an explicit `shared_buffers`, the snapshot container runs with `fsync=off`.
- This is accepted for the MVP because the replay is SELECT-only and every run is rolled back, so durability cost is never part of a measured run. It only shortens the restore and the cloning of variant databases.
- Write workloads (US4.4, index write overhead) must revisit this setting, because `fsync` changes the cost of writes and commits.
- All settings are recorded with every result.

## Amendment 2026-11-28: values the collector does not record (defect E2E-2)
The manual end-to-end test on Spring PetClinic (2026-11-27) found verifications of index suggestions REFUSED for two statement forms that Hibernate emits on PostgreSQL:
- `... offset ? rows fetch first ? rows only` (paging): the synthesis refused a pagination parameter unless the caller supplied a value, and the worker never did;
- `col = any (?)` with one array parameter (batch loads, multi-valued parameters): the column inference did not recognise the form.

The collector records parameter shapes, never values (ADR 0004, NFR4), so neither the page size and offset nor the number of array elements of the captured execution is known. Options were (A) fixed, documented values in the synthesis settings, or (B) let the collector send small integer values for pagination and an array-cardinality bucket, which touches NFR4, the protocol, both starters and ingest. The owner chose A on 2026-11-28.

Decision:
- `SynthesisConfig` gains `rowLimit` (default 20, Spring Data's default page size) for `LIMIT ?` and `FETCH FIRST|NEXT ? ROWS`, `rowOffset` (default 0, the first page) for `OFFSET ?`, and `arrayElements` (default 16) for `col = any (?)`. A value from `FocusedStatement.fixedValues` still wins.
- `col = any (?)` (only with `=`) is related to its column and gets `arrayElements` consecutive tuples of the deterministic sampling order, bound with `createArrayOf` and the column's type (serial types as their integer types).
- Both variants run with the same values; the three settings are part of `evidence.synthesis` and each parameter's description names where its value came from.

Consequences and limitations:
- Such statements are now replayed instead of refused. The measured effect holds for the configured values, not necessarily for the application's real page size or batch size; deeper pages (large offsets) are not measured.
- 16 array elements is a convention, not a measurement: the PetClinic `@BatchSize` check above saw arrays of one owner's pet ids (about 4) without padding. For a statement whose real arrays are small, the replay overstates the work per statement on both variants.
- Option B stays possible later; it would need its own decision because it relaxes "no values" for pagination parameters.
