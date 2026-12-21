# qopt-replay

Snapshot database, parameter synthesis, workload replay and measurement protocol of ADR 0005 (US4.1); input to the
verdict of ADR 0006 (`qopt-verdict`). Plain Java 17, no Spring. Dependencies: `qopt-verdict`, `qopt-protocol`,
PostgreSQL JDBC (BSD-2), Testcontainers PostgreSQL (MIT). **Never connects to the target database**: its only input
is a registered `pg_dump -Fc` file.

```mermaid
flowchart LR
    D[pg_dump -Fc] -->|hash, restore, ANALYZE| T[(qopt_template)]
    T -->|FILE_COPY| B[(v_n_before)]
    T -->|FILE_COPY + change| A[(v_n_after)]
    T --> R[(qopt_analysis<br/>read-only, EXPLAIN)]
    S[ParamShape + SQL] -->|synthesis| P[parameter sets]
    P --> M[probe → 3 warm-ups → calibrate → n interleaved runs]
    B --> M
    A --> M
    M --> V[qopt-verdict] --> E[VerificationResult + evidence]
```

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
| Item | Rule |
|---|---|
| Container | one PostgreSQL per job; default `postgres:18.0@sha256:41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c` (pinned PetClinic image). Image must be pinned by digest; after start the repository digests must contain it, else start-up fails |
| Limits | 2 CPUs, 2 GiB (swap = memory), 256 MiB `/dev/shm`; checked in the Docker host config and the cgroup v2 files (`cpu.max`, `memory.max`); mismatch fails; cgroup v1 → evidence note |
| Server settings | `jit=off`, `autovacuum=off`, `shared_buffers=512MB` (configurable), `fsync=off` (accepted for SELECT-only rolled-back runs; write workloads must revisit) |
| Restore | SHA-256 on host and in the container (mismatch fails); `pg_restore --list` refuses a dump from a newer major; restore into `qopt_template` with `--no-owner --no-privileges --exit-on-error` within `restoreTimeout` (30 min), `ANALYZE`; template set `is_template true allow_connections false` |
| Variants | `CREATE DATABASE ... TEMPLATE qopt_template STRATEGY = FILE_COPY` (data and statistics copied): `v<n>_before`, `v<n>_after` |
| Connections | `CONNECT` revoked from `PUBLIC` everywhere; only the container administrator reaches them; `prepareThreshold=5` (server-side prepare inside the warm-up); `plan_cache_mode` recorded |
| Analysis copy `qopt_analysis` | read-only **by privileges**: role `qopt_reader` (`pg_read_all_data` only, `CONNECT` on this copy only) plus `default_transaction_read_only`. `ReplayIT` proves: temp table → 25006; `DELETE`/`CREATE TABLE` with read-only off → 42501; no connect to template or variants; cloning works with a reader open |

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

| Rule | |
|---|---|
| Fixed settings | the collector records no values (NFR4), so row limit, offset and array size are `SynthesisConfig` settings, the same for both variants and recorded (ADR 0005 amendment 2026-11-28, defect E2E-2): the effect holds for those values |
| Refused form | a placeholder followed by an operator (`? + 1`, `? \|\| '%'`, `?::int`) |
| Deterministic sampling | per table, distinct tuples ordered by `md5(tuple::text \|\| ':' \|\| seed)`, first `parameterSets x occurrences` taken; columns of one table sampled as tuples (same row) |
| Masked `ESCAPE` | Hibernate's `escape '\'` arrives as `escape ?`; restored as `'\'` (patterns are backslash-escaped), noted in the statement notes. Statements from collectors before 2026-11-25 are refused ("placeholders but parameter shapes") |

### Refusals
Verification is refused (`ReplayRefusedException`) when:
- a placeholder is not in one of the forms above (a function or cast around the column, arithmetic, `ANY(?)` with an operator other than `=`, an array constructor, a function argument, a derived table alias, an unknown alias, an unqualified column with several tables, an alias bound to two different tables);
- a LIKE shape has a leading wildcard;
- the number of placeholders differs from the number of shapes (another inline literal was masked and cannot be restored);
- the sampled column has no non-null value on the snapshot, or the workload fails on the snapshot;
- a statement is not a `SELECT` (MVP), the index change is not a single `CREATE [UNIQUE] INDEX`, or a statement does not read the indexed table.

## Workloads (`workload`)
| Workload | How |
|---|---|
| Index | focused statements in captured order, once per parameter set (default 10), results read to the end; after-variant gets the DDL; both `ANALYZE`d |
| N+1 before | parent statement, then one child statement per distinct id (order of first appearance) |
| N+1 after | one batch statement with the same ids (none if no parent rows). Default `fk = any (?)` with one array parameter (what Hibernate 6.6.29 emits for `@BatchSize` on PetClinic); `BatchForm.IN_LIST` gives `IN (?, ...)` |
| Template | `NPlusOneChange.batchFetch` derives it from the child statement (id predicate exactly `= ?`), or an explicit template |
| Batch size (ADR 0035) | ids of one parent execution in batches of at most `batchSize`; 0 = all in one; ids and digest independent of batching |
| Parent key | a column label, or child table + FK column, resolved on the copy (referenced column, else the single-column PK, else refused); id read from the first result column whose table and column match (JDBC metadata) |
| Consistency | both variants must read the same ids and row count, else the verification fails |

## Measurement protocol (`measure`)
```mermaid
flowchart LR
    P["Probe<br/>1 run per variant, rolled back<br/>counts, child-id digest, EXPLAIN JSON"] --> W["Warm-up<br/>3 rounds (before, after)"]
    W --> C["Calibrate once<br/>reps = ceil(50 ms / fastest), ≤ 1000<br/>same for both variants"]
    C --> M["Measure<br/>n ≥ 10 pairs; Random(orderSeed)<br/>picks the order inside each pair"]
    M --> V["VerdictCalculator.evaluate<br/>(wall times, ms)"]
```

| Rule | |
|---|---|
| A run | one transaction, always rolled back; client wall time (`System.nanoTime`) of all repetitions over JDBC, without the rollback; statement count recorded |
| Latency model | configurable per-statement latency (default 0) added on the client: park until 50 µs before the deadline, then spin. Configured total and waited time stored; with 0.2 ms configured about 0.20001 ms observed |
| Lost connection (SQLSTATE 08) | an error, not a refusal |
| Notes | repetition count at the cap; a variant's median below `minRunNanos` |
| Why this order | calibrating from one cold execution set too few repetitions; warming up with one repetition left drift into the first runs (413-530 ms vs 365 ms). In a fresh JVM measured runs can still fall below 50 ms (N+1 after-medians 47-50 ms in the smoke runs); the note shows it |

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

Synthesized values are not stored (the snapshot may hold personal data, NFR4); their digest shows whether two
verifications used the same values.

## Tests
```bash
./mvnw -pl qopt-replay -am test      # unit tests, no Docker
DOCKER_HOST=unix://$HOME/.colima/default/docker.sock \
TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock \
./mvnw -pl qopt-replay -am verify    # plus ReplayIT on Docker
```
| Test | Covers |
|---|---|
| `ColumnInferenceTest` | PetClinic statements (masked `escape ?`, paging, visits child), joins, aliases, `BETWEEN`, `IN`, reversed comparisons, qualified and quoted names; 16 refusal cases |
| `ParameterSynthesizerPlanTest`, `LikePatternsTest` | refusals, fixed values, pagination settings, `= any (?)` arrays, NULL shapes, prefix lengths, escaping |
| `MeasurementProtocolTest` | n < 10 rejected, ADR defaults, seeded balanced interleaving, calibration from warm-ups, cap and short-median notes, latency accounting, runner phases with fake executors |
| `NPlusOneSqlTest` | `= any (?)` template matches Hibernate SQL, `IN (?)` expansion, exact `=`, input validation |
| `ReplayIT` (about 30 s) | PetClinic-shaped database (60,000 owners, 2-4 pets, 0-6 visits) dumped with `pg_dump -Fc`, each test from that file in its own container |

| `ReplayIT` case | Asserts |
|---|---|
| Index (prefix `LIKE` on `owners.last_name`, `text_pattern_ops`) | ratio < 1; counts; full evidence (digest, limits, hashes, versions, settings, collation `en_US.utf8`, seed order); Seq Scan before, new index after, index only in the after database; analysis copy read-only |
| Index with configured values (E2E-2) | offset, row limit, array size named in the evidence; same rows in both variants |
| N+1 (latency 0.2 ms, `= any (?)` and `IN (...)`) | > 1 child statement before, exactly 1 after; same digest and rows in both forms; latency per run; plan labels |
| Isolation | write workload leaves the variant checksum unchanged; committed changes do not reach template or later variants; container gone after `close()`; fresh container from the file is clean |

Measured numbers of the ITs, with command, commit, date and host: [`docs/experiments/replay-it-smoke-2026-11-01.md`](../docs/experiments/replay-it-smoke-2026-11-01.md). It is a smoke run, not an experiment.

## Limitations
From ADR 0005, plus:

| Limitation | Effect |
|---|---|
| Synthetic parameters | may differ from production values and selectivity; LIKE prefix length comes from a coarse bucket (a recorded assumption that changes the effect size) |
| Independent sampling per table | a join predicate on two tables can select no rows |
| Distinct values weighted equally | frequent and rare values equally likely |
| N+1 after-variant is SQL-level | Hibernate hydration not measured; `JOIN FETCH`, other ORMs or versions emit other SQL |
| Child ids from the snapshot | child count follows snapshot data, not captured counts |
| Unit = one parent execution | Hibernate may batch ids of several parent executions; the replay does not (ADR 0035) |
| Latency is a model | changes the N+1 effect size; stored with the result |
| Runs rolled back | commit cost and index write overhead not measured (US4.4) |
| Column inference is a lexer | nested scopes flattened; unsupported forms refused, not guessed |
| Laptop and Docker noise | many verdicts may be `INCONCLUSIVE`; the IT does not assert the verdict |
| Docker socket | the worker container needs it (ADR 0007) |
