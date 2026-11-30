# qopt-replay

Snapshot database, parameter synthesis, workload replay and measurement protocol of ADR 0005 (`docs/decisions/0005-replay-design.md`), US4.1, and the input to the verdict of ADR 0006 (US4.2, via `qopt-verdict`). Plain Java 17 (ADR 0020; it was Java 21 until step B2), no Spring. Dependencies: `qopt-verdict`, `qopt-protocol`, PostgreSQL JDBC driver (BSD-2-Clause), Testcontainers PostgreSQL (MIT, used as a library to run the per-job container, ADR 0007).

The module never connects to the target database. Its only input is a registered `pg_dump -Fc` file.

## Usage
```java
Path dump = Path.of("petclinic.dump");                         // registered pg_dump -Fc file
try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
    Verifier verifier = new Verifier(snapshot, MeasurementConfig.defaults(), SynthesisConfig.defaults(),
            VerdictConfig.defaults());

    // index recommendation (US3.1)
    List<ParamShape> shapes = List.of(new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_8, false, true));
    VerificationResult index = verifier.verifyIndex(new IndexChange(
            "create index on owners (last_name text_pattern_ops)",
            List.of(new FocusedStatement(
                    "select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape ?", shapes))));

    // N+1 fix (US3.2): parent statement, child statement per parent row, batch statement of the fix
    VerificationResult nPlusOne = new Verifier(snapshot,
            MeasurementConfig.defaults().withLatencyPerStatement(Duration.ofNanos(200_000)),
            SynthesisConfig.defaults(), VerdictConfig.defaults())
            .verifyNPlusOne(NPlusOneChange.batchFetch(
                    new FocusedStatement("select p1_0.id,p1_0.name from pets p1_0 where p1_0.owner_id=?",
                            List.of(new ParamShape(1, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false))),
                    "id",                                              // parent column holding the child id
                    "select v1_0.id,v1_0.visit_date from visits v1_0 where v1_0.pet_id=?"));

    index.verdict().verdict();          // IMPROVES / NEUTRAL / DEGRADES / INCONCLUSIVE
    index.wallNanos(Variant.BEFORE);    // raw measured run times
    index.evidence();                   // seeds, latency, repetitions, limits, digests, settings

    AnalysisDatabase analysis = snapshot.analysisDatabase();   // read-only copy for EXPLAIN (US2.2)
    DataSource ds = analysis.dataSource();
}                                       // close() removes the container and every database in it
```
`ReplayRefusedException` means verification would have to guess and is refused before any measurement, with the reason in the message (see "Refusals").

## Snapshot database (`snapshot`)
- One PostgreSQL container per job. Image `postgres:18.0@sha256:41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c` by default (the image of the pinned PetClinic, `bench/petclinic/README.md`), configurable with `ContainerSettings.withImage`.
- The image must be pinned by digest (`name@sha256:<64 hex>`, enforced by `ContainerSettings`). After start, the image's repository digests must contain that digest; otherwise, or if the image cannot be inspected, start-up fails.
- Limits through the create-container command: 2 CPUs (`NanoCpus`), 2 GiB memory (swap equal to memory), 256 MiB `/dev/shm`. Checked after start in two places:
  - the container's Docker host configuration;
  - the cgroup v2 files inside the container, `/sys/fs/cgroup/cpu.max` (quota/period) and `memory.max`.

  If the cgroup values differ from the request, start-up fails. If the files cannot be read (cgroup v1), an evidence note says that only the host configuration was checked.
- Server settings: `jit=off`, `autovacuum=off`, `shared_buffers=512MB` (configurable), `fsync=off`. `fsync=off` is accepted in the ADR 0005 amendment for SELECT-only rolled-back runs; write workloads (US4.4) must revisit it.
- Restore:
  - The dump file is hashed with SHA-256 on the host, copied into the container, and hashed again there with `sha256sum`; a mismatch fails.
  - `pg_restore --list` reads the archive header. A dump taken from a newer major version than the server is refused. The versions it was dumped from and dumped by are recorded.
  - The archive is restored once with `pg_restore --no-owner --no-privileges --exit-on-error` into `qopt_template`, within `restoreTimeout` (default 30 min), followed by `ANALYZE`.
  - The template is then set to `is_template true allow_connections false`, so no open session can block cloning.
- Variants: `CREATE DATABASE <name> TEMPLATE qopt_template STRATEGY = FILE_COPY` (the "fast file copy" of ADR 0005), so data and planner statistics are copied. Each verification gets `v<n>_before` and `v<n>_after`.
- Connections: `CONNECT` is revoked from `PUBLIC` on the administration database, the template, every variant and the analysis copy. Only the container's administrator reaches them.
- Analysis copy: `qopt_analysis`, cloned on first use. It is **read-only by privileges**:
  - Role `qopt_reader` is not a superuser and holds only `pg_read_all_data`.
  - It has `CONNECT` on the analysis copy only.
  - `default_transaction_read_only = on` is also set, but a session can switch that off; the privileges still refuse writes.
  - `ReplayIT` checks the following: a temporary table fails under read-only mode (SQLSTATE 25006); `DELETE` and `CREATE TABLE` fail with read-only mode switched off (42501); the reader cannot connect to the template or a variant; and cloning still works while a reader session is open.
- Connection URLs set `prepareThreshold=5` explicitly (the pgjdbc default), so statements become server-side prepared after five executions, inside the warm-up. `plan_cache_mode` is recorded with the other settings.

## Parameter synthesis (`params`)
Input: normalized SQL with `?` and one `ParamShape` per bind parameter.

`ColumnInference` relates each `?` to a column, resolving aliases from `FROM` and `JOIN`:

| Predicate | Value |
|---|---|
| `col = ?`, `? = col`, `col IN (?, ...)` | sampled value of the column |
| `col = any (?)` (one array parameter; Hibernate's form on PostgreSQL for batch loads) | SQL array of `arrayElements` (default 16) values of the column, consecutive tuples of the sampling order, bound with `createArrayOf` and the column's type |
| `col < ? `, `>`, `<=`, `>=`, `<>`, `!=` | sampled value of the column |
| `col BETWEEN ? AND ?` | two sampled values, put in order by the database (`min`, `max` under the column's type and collation) |
| `col LIKE ?` / `ILIKE`, shape with trailing `%` | escaped prefix of a sampled value + `%`; the prefix length is `likePrefixLength` (default 3) clamped to the shape's length bucket |
| `col LIKE ?`, shape without wildcards | escaped sampled value |
| shape `isNull` | `NULL` as captured |
| `LIMIT ?`, `FETCH FIRST ? ROWS` | `rowLimit` (default 20, Spring Data's default page size), unless `FocusedStatement.fixedValues` has a value |
| `OFFSET ?` | `rowOffset` (default 0, the first page), unless `FocusedStatement.fixedValues` has a value |

The collector records no values (NFR4), so the row limit, the offset and the array size cannot be taken from the captured execution; they are settings of `SynthesisConfig`, the same for both variants and recorded with the result (ADR 0005 amendment of 2026-11-28, defect E2E-2). The measured effect therefore holds for those values, not necessarily for the page or batch size the application used.

A placeholder followed by an operator (`? + 1`, `? || '%'`, `?::int`) is refused.

Sampling is deterministic: per table, the distinct tuples of the needed columns are ordered by `md5(tuple::text || ':' || seed)` and the first `parameterSets x occurrences` are taken. The order depends only on the data and the seed, not on the physical row order. Columns of one table are sampled as tuples, so values used together come from the same row.

The collector masks inline literals as well, so Hibernate's `escape '\'` arrives as `escape ?` (and `escape '\' fetch first ? rows only` as `escape ? fetch first ? rows only`; collectors before 2026-11-25 masked the escape literal and the rest of the statement as one `?`, and such stored statements are refused with "placeholders but parameter shapes"). A masked `ESCAPE` literal is restored as `'\'`: the synthesized patterns are escaped with a backslash, so the escape character belongs to the generated value. This rewrite is recorded in the statement notes.

### Refusals
Verification is refused (`ReplayRefusedException`) when:
- a placeholder is not in one of the forms above (a function or cast around the column, arithmetic, `ANY(?)` with an operator other than `=`, an array constructor, a function argument, a derived table alias, an unknown alias, an unqualified column with several tables, an alias bound to two different tables);
- a LIKE shape has a leading wildcard;
- the number of placeholders differs from the number of shapes (another inline literal was masked and cannot be restored);
- the sampled column has no non-null value on the snapshot, or the workload fails on the snapshot;
- a statement is not a `SELECT` (MVP), the index change is not a single `CREATE [UNIQUE] INDEX`, or a statement does not read the indexed table.

## Workloads (`workload`)
- **Index.** The focused statements in captured order, each once per parameter set (default 10 sets), every result set read to the end. The after-variant gets the DDL; then both variants are `ANALYZE`d, so both have statistics from the same procedure.
- **N+1.** Per parameter set, the parent statement runs first and the child ids are read from its result in the same run. Duplicate ids are removed in order of first appearance (the ORM loads each entity once).
  - Before: one child statement per id.
  - After: one batch statement with the same ids, or none when the parent returned no rows.
  - Default batch form: `fk = any (?)` with one SQL array parameter (`createArrayOf` with the key column's type). This is what Hibernate 6.6.29 emits for `@BatchSize` on the pinned PetClinic (ADR 0005 amendment, `bench/petclinic/results/batchsize-20261101-224050.txt`).
  - `BatchForm.IN_LIST` gives `IN (?, ..., ?)` instead.
  - `NPlusOneChange.batchFetch` derives the template from the child statement, whose id predicate must be exactly `= ?`. An explicit template can be given.
  - Batch size (`NPlusOneChange.batchSize`, ADR 0035): the ids of one parent execution go in consecutive batch statements of at most that many ids, as `@BatchSize(size = n)` limits a batch; 0 sends all of them in one statement. The ids and their digest do not depend on the batching.
  - Parent key (`NPlusOneChange.ParentKey`): a column label, or the child table and foreign key column. The foreign key form is resolved on the copy before the replay: the column the single-column foreign key references, or without one the single-column primary key of the parent table, otherwise the verification is refused. The id is read from the first result column whose table and column (JDBC metadata) match, so a repeated label (`p1_0.id`, `t1_0.id`) does not pick the wrong column. The resolution is a note in the evidence.
  - Both variants must read the same ids and the same number of rows; otherwise the verification fails.

## Measurement protocol (`measure`)
1. **Probe.** One execution per variant without latency, rolled back.
   - It checks that the SQL runs, and records statements, child statements, rows and the child-id digest (`Evidence.beforeWorkload`, `afterWorkload`).
   - It also records `EXPLAIN (FORMAT JSON)` of every statement on both variants, using the first parameter set (`Evidence.beforePlans`, `afterPlans`).
   - A lost connection (SQLSTATE class 08) is reported as an error, not as a refusal.
2. **Warm-up.** 3 discarded rounds, each one run per variant (before, then after).
   - The first round executes the workload once.
   - Each later round uses the repetition count calibrated from the fastest per-execution time seen so far (wall time / repetitions).
3. **Calibration, once, after the warm-ups.**
   - Source: the fastest per-execution time of all warm-up runs.
   - If that time is shorter than `minRunNanos` (default 50 ms), each run repeats the workload `ceil(50 ms / fastest)` times, at most `maxRepetitions` (default 1000).
   - Both variants use the same count, so a run is the same amount of work on both sides.
   - An evidence note is added when the count hits the cap or a variant's median measured run is still below `minRunNanos`.
4. **Measurement.** n runs per variant (default 10; fewer than 10 is rejected). The order is `n` pairs; a `java.util.Random(orderSeed)` coin decides per pair whether before or after goes first. This keeps both variants spread evenly over time (drift affects them alike) while the order inside each pair is random. `java.util.Random` has a specified algorithm, so a recorded seed reproduces the order.

Each run is one transaction (`autoCommit=false`, the driver sends `BEGIN` with the first statement) that is always rolled back. One run = client-side wall time (`System.nanoTime`) of all repetitions over JDBC, without the rollback. The statement count of every run is recorded. A configurable per-statement latency (default 0) is added on the client before every statement. The thread parks until 50 µs before the deadline and spins for the rest, so the latency is part of the wall time. Each run stores the configured total (`statements x latency`) and the time actually waited. `RunSample.effectiveLatencyPerStatementNanos()` gives waited ÷ statements, to report next to the configured value; with 0.2 ms configured, about 0.20001 ms was observed in `ReplayIT`.

The verdict is `VerdictCalculator.evaluate` on the measured wall times in milliseconds.

History:
- The first version calibrated from one cold execution, which set the repetition count too low.
- A version that warmed up with one repetition left a drift into the first measured runs (in one IT run, 413-530 ms against about 365 ms later).
- The current order addresses both. Calibration still comes from warm-up runs, so in a fresh JVM, where client-side JIT warm-up is still under way, measured runs can end up faster than calibrated and below 50 ms. The evidence note shows this. In a run before the final commit, the first N+1 verification in the JVM had medians of 33-46 ms. In the two smoke runs on the final code, N+1 after-medians were 47-50 ms, just under the target; see the smoke note.

## Evidence (`VerificationResult`)
| Field | Content |
|---|---|
| `runs` | every run in execution order: phase (calibration, warm-up, measured), variant, repetitions, wall time, statements, injected and waited latency |
| `verdict` | `VerdictResult` of `qopt-verdict` (ratio, Welch CI, speedup, baseline CV, medians, p95, bootstrap check) |
| `evidence.snapshot` | image reference, image id, repository digests (contain the pin), container id, requested CPU and memory limits, the limits in the Docker host configuration and in the container's cgroup (`cpu.max`, `memory.max`), shm size, snapshot SHA-256 (host and container agree) and size, versions the dump was taken from and written by, `version()`, settings from `pg_settings` (`jit`, `autovacuum`, `shared_buffers`, `work_mem`, `effective_cache_size`, `random_page_cost`, `max_parallel_workers_per_gather`, `fsync`, `synchronous_commit`, `default_statistics_target`, `plan_cache_mode`, `server_version`), template collation, JDBC driver version, `prepareThreshold`, JVM vendor and version, container notes |
| `evidence.measurement` | warm-ups, measured runs, order seed, per-statement latency, minimum run time, maximum repetitions |
| `evidence.synthesis` | parameter sets, synthesis seed, LIKE prefix length, row limit, offset and array size |
| `evidence.repetitions`, `calibrationNanos`, `order` | calibration result and the measured order |
| `evidence.beforeDatabase`, `afterDatabase`, `change` | variant database names, the DDL or the before/after SQL of the N+1 fix |
| `evidence.statements` | per replayed statement: executable SQL, number of parameter sets, how each parameter was obtained, rewrites and caveats, SHA-256 of the synthesized values, caller-supplied fixed values (e.g. offset, page size) |
| `evidence.beforeWorkload`, `afterWorkload` | probe of one execution: statements, child statements, rows, child-id digest |
| `evidence.beforePlans`, `afterPlans` | `EXPLAIN (FORMAT JSON)` per statement and variant, first parameter set (N+1: parent, child or batch) |
| `evidence.notes`, `startedAt`, `finishedAt` | caveats: container limits not readable, repetition cap, medians below the minimum run time, different row counts between index variants |

Synthesized values themselves are not part of the result: they come from the snapshot, which may contain personal data, and the result is stored in the metadata database (NFR4). The digest shows whether two verifications used the same values.

## Tests
```bash
./mvnw -pl qopt-replay -am test      # unit tests, no Docker
DOCKER_HOST=unix://$HOME/.colima/default/docker.sock \
TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock \
./mvnw -pl qopt-replay -am verify    # plus ReplayIT on Docker
```
- `ColumnInferenceTest`: PetClinic statements (owner search with masked `escape ?` and paging, visits child statement), joins, aliases, `BETWEEN`, `IN`, reversed comparisons, schema-qualified and quoted names; 16 refusal cases, including operators after the placeholder.
- `ParameterSynthesizerPlanTest`, `LikePatternsTest`: refusals (placeholder/shape mismatch, unresolved, leading wildcard, non-contiguous shapes), fixed values, configured pagination values, `= any (?)` arrays, NULL shapes, prefix lengths per bucket, escaping.
- `MeasurementProtocolTest`: n < 10 rejected, ADR defaults, interleaving deterministic for a seed and balanced per pair, repetition calibration, calibration from warm-ups instead of the cold first execution, cap and short-median notes, latency accounting (real clock and fake clock), effective latency, the runner's phases and order with fake executors.
- `NPlusOneSqlTest`: the `= any (?)` template matches the captured Hibernate SQL, `IN (?)` expansion, exact `=` required, input validation of the change records including the indexed-table check.
- `ReplayIT` (about 30 s, see the smoke note for measured times): a PetClinic-shaped database (`src/test/resources/petclinic-shaped.sql`: PetClinic tables and indexes, 60,000 seeded owners, 2-4 pets each, 0-6 visits per pet) is generated in a throwaway container and dumped with `pg_dump -Fc`; each test works from that file only, in its own snapshot container.
  - Index: owner search and count with prefix `LIKE` on `owners.last_name`. The after-variant gets a `text_pattern_ops` index; the before-variant has only PetClinic's default btree index, which cannot serve the prefix `LIKE` under `en_US.utf8`.
    - Asserts: ratio below 1, run and statement counts.
    - Evidence: digest pin, Docker and cgroup limits, host and container hash, dump versions, settings including `fsync` and `plan_cache_mode`, collation `en_US.utf8`, `prepareThreshold`, driver and JVM versions, fixed values, order from the seed.
    - Plans and indexes: the before plan has a Seq Scan, the after plan uses the new index, and the index exists only in the after database.
    - The analysis copy is read-only.
  - Index without values from the caller (defect E2E-2): the owner search with `offset ? rows fetch first ? rows only`, `owners.city = any (?)` and `owners.id = any (?) fetch first ? rows only`, index on `owners (city)`; the evidence names the configured offset, row limit and array size, and both variants read the same rows.
  - N+1: pets of one owner, visits per pet, latency 0.2 ms, run once with the default `= any (?)` form and once with `IN (...)`.
    - Asserts: more than one child statement before and exactly one after; the same child-id digest and rows in both forms.
    - Also: statement counts per run, injected and waited latency per run, and plan labels.
  - Isolation: a workload that inserts, updates and deletes inside the protocol leaves the variant checksum (count and md5 of all `visits` rows) unchanged; a committed index and delete in one variant do not reach the template or a later variant; after `close()` Docker no longer lists the container; a new container from the same file has neither the variant databases nor the index.

Measured numbers of the ITs, with command, commit, date and host: [`docs/experiments/replay-it-smoke-2026-11-01.md`](../docs/experiments/replay-it-smoke-2026-11-01.md). It is a smoke run, not an experiment.

## Limitations
From ADR 0005, plus those of this implementation:
- Synthetic parameters may differ from the production distribution of values and selectivity. A LIKE prefix length is chosen from a coarse length bucket (`'%'` and `'Abc%'` both fall into `UP_TO_8`), so the prefix length is a recorded assumption that changes the effect size.
- Columns of different tables are sampled independently, so a join predicate on two tables can select no rows.
- Sampling weights distinct values equally, not by their frequency: a value that occurs in half the rows is as likely to be chosen as a value that occurs once.
- The N+1 after-variant is an SQL-level equivalent. Its default form matches the SQL Hibernate 6.6.29 emits for `@BatchSize` on PetClinic, but Hibernate hydration is not measured, and other fixes (`JOIN FETCH`, other ORMs or versions) can emit different SQL.
- N+1 child ids come from the parent result on the snapshot, so the child statement count follows the snapshot data, not the counts captured in the application.
- The unit of an N+1 replay is one parent execution. A request that runs the parent statement several times (PetClinic's owner list runs the pets statement once per owner) is replayed as several requests, and Hibernate may put ids of several parent executions into one batch, which the replay does not (ADR 0035).
- The per-statement latency is a model of network cost, not a measurement; it changes the N+1 effect size and is stored with the result. Parking overshoots the deadline (recorded as waited latency).
- Runs are rolled back: commit cost is not measured. SELECT-only replay ignores the write overhead of an index (US4.4, Should).
- Column inference is a lexer with simple rules, not a SQL parser; nested scopes are flattened. Anything outside the supported forms is refused, not guessed.
- Laptop and Docker noise: many verdicts may be `INCONCLUSIVE` (ADR 0006); the IT does not assert the verdict.
- The platform container needs the Docker socket (ADR 0007).
