# qopt-replay

Snapshot database, parameter synthesis, workload replay and measurement protocol of ADR 0005 (`docs/decisions/0005-replay-design.md`), US4.1, and the input to the verdict of ADR 0006 (US4.2, via `qopt-verdict`). Plain Java 21, no Spring. Dependencies: `qopt-verdict`, `qopt-protocol`, PostgreSQL JDBC driver (BSD-2-Clause), Testcontainers PostgreSQL (MIT, used as a library to run the per-job container, ADR 0007).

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
- Limits through the create-container command: 2 CPUs (`NanoCpus`), 2 GiB memory (swap equal to memory), 256 MiB `/dev/shm`. The limits Docker reports back for the container are recorded next to the requested ones.
- Server settings: `jit=off`, `autovacuum=off`, `shared_buffers=512MB` (configurable), `fsync=off`. `fsync=off` is a choice of this module, not of ADR 0005: the copy is disposable and every run is rolled back, so durability is never measured; it only speeds up the restore and `CREATE DATABASE`.
- Restore: the dump file is hashed (SHA-256), copied into the container and restored once with `pg_restore --no-owner --no-privileges --exit-on-error` into `qopt_template`, followed by `ANALYZE`. The template is then marked `is_template`.
- Variants: `CREATE DATABASE <name> TEMPLATE qopt_template`, so data and planner statistics are copied. Each verification gets `v<n>_before` and `v<n>_after`.
- Analysis copy: `qopt_analysis`, cloned on first use. Role `qopt_reader` (not superuser) with only `pg_read_all_data` and `default_transaction_read_only = on`. Writes and DDL fail (checked in `ReplayIT`).

## Parameter synthesis (`params`)
Input: normalized SQL with `?` and one `ParamShape` per bind parameter.

`ColumnInference` relates each `?` to a column, resolving aliases from `FROM` and `JOIN`:

| Predicate | Value |
|---|---|
| `col = ?`, `? = col`, `col IN (?, ...)` | sampled value of the column |
| `col < ? `, `>`, `<=`, `>=`, `<>`, `!=` | sampled value of the column |
| `col BETWEEN ? AND ?` | two sampled values, put in order by the database (`min`, `max` under the column's type and collation) |
| `col LIKE ?` / `ILIKE`, shape with trailing `%` | escaped prefix of a sampled value + `%`; the prefix length is `likePrefixLength` (default 3) clamped to the shape's length bucket |
| `col LIKE ?`, shape without wildcards | escaped sampled value |
| shape `isNull` | `NULL` as captured |
| `LIMIT ?`, `OFFSET ?`, `FETCH FIRST ? ROWS` | only from `FocusedStatement.fixedValues`, recorded as caller-supplied |

Sampling is deterministic: per table, the distinct tuples of the needed columns are ordered by `md5(tuple::text || ':' || seed)` and the first `parameterSets x occurrences` are taken. The order depends only on the data and the seed, not on the physical row order. Columns of one table are sampled as tuples, so values used together come from the same row.

The collector masks inline literals as well, so Hibernate's `escape '\'` arrives as `escape ?`. A masked `ESCAPE` literal is restored as `'\'`: the synthesized patterns are escaped with a backslash, so the escape character belongs to the generated value. This rewrite is recorded in the statement notes.

### Refusals
Verification is refused (`ReplayRefusedException`) when:
- a placeholder is not in one of the forms above (a function or cast around the column, arithmetic, `ANY(?)`, a function argument, a derived table alias, an unknown alias, an unqualified column with several tables, an alias bound to two different tables);
- a pagination value has no fixed value;
- a LIKE shape has a leading wildcard;
- the number of placeholders differs from the number of shapes (another inline literal was masked and cannot be restored);
- the sampled column has no non-null value on the snapshot, or the workload fails on the snapshot;
- a statement is not a `SELECT` (MVP), or the index change is not a single `CREATE [UNIQUE] INDEX`.

## Workloads (`workload`)
- **Index.** The focused statements in captured order, each once per parameter set (default 10 sets), every result set read to the end. The after-variant gets the DDL; then both variants are `ANALYZE`d, so both have statistics from the same procedure.
- **N+1.** Per parameter set, the parent statement runs first and the child ids are read from its result in the same run. Duplicate ids are removed in order of first appearance (the ORM loads each entity once). Before: one child statement per id. After: one `IN (?, ..., ?)` statement with the same ids, or none when the parent returned no rows. `NPlusOneChange.batchFetch` derives the batch statement from the child statement (`= ?` becomes `in (?)`); an explicit template with `IN (?)` can be given instead. Both variants must read the same ids and the same number of rows; otherwise the verification fails.

## Measurement protocol (`measure`)
1. **Probe.** One execution per variant without latency, rolled back: checks that the SQL runs and records statements, child statements, rows and the child-id digest (`Evidence.beforeWorkload`, `afterWorkload`).
2. **Calibration, once.** One single execution per variant (discarded). If the faster one is shorter than `minRunNanos` (default 50 ms), each run repeats the workload `ceil(50 ms / fastest)` times (at most `maxRepetitions`, default 1000). Both variants use the same count, so a run is the same amount of work on both sides.
3. **Warm-up.** 3 discarded runs per variant, alternating before/after, with the calibrated repetition count.
4. **Measurement.** n runs per variant (default 10; fewer than 10 is rejected). The order is `n` pairs; a `java.util.Random(orderSeed)` coin decides per pair whether before or after goes first. This keeps both variants spread evenly over time (drift affects them alike) while the order inside each pair is random. `java.util.Random` has a specified algorithm, so a recorded seed reproduces the order.

Each run is one transaction (`autoCommit=false`, the driver sends `BEGIN` with the first statement) that is always rolled back. One run = client-side wall time (`System.nanoTime`) of all repetitions over JDBC, without the rollback. The statement count of every run is recorded. A configurable per-statement latency (default 0) is added on the client before every statement by parking the thread until the deadline, so it is part of the wall time; each run stores the configured total (`statements x latency`) and the time actually waited (larger by the parking overshoot).

The verdict is `VerdictCalculator.evaluate` on the measured wall times in milliseconds.

The calibration-then-warm-up order is this module's reading of "calibrate once" in ADR 0005. In a first version the warm-ups ran with one repetition and the measured runs with several; in one IT run the first before runs were then slower than the later ones (413-530 ms vs about 365 ms, baseline CV 14%). With warm-ups at the calibrated count the baseline CV in the next run was 2.5% (see `ReplayIT` below). These are two single runs, not a study.

## Evidence (`VerificationResult`)
| Field | Content |
|---|---|
| `runs` | every run in execution order: phase (calibration, warm-up, measured), variant, repetitions, wall time, statements, injected and waited latency |
| `verdict` | `VerdictResult` of `qopt-verdict` (ratio, Welch CI, speedup, baseline CV, medians, p95, bootstrap check) |
| `evidence.snapshot` | image reference, image id, repository digests, container id, requested and applied CPU and memory limits, shm size, snapshot SHA-256 and size, `version()`, settings from `pg_settings` (`jit`, `autovacuum`, `shared_buffers`, `work_mem`, `effective_cache_size`, `random_page_cost`, `max_parallel_workers_per_gather`, `fsync`, `synchronous_commit`, `default_statistics_target`, `server_version`) and database collation |
| `evidence.measurement` | warm-ups, measured runs, order seed, per-statement latency, minimum run time, maximum repetitions |
| `evidence.synthesis` | parameter sets, synthesis seed, LIKE prefix length |
| `evidence.repetitions`, `calibrationNanos`, `order` | calibration result and the measured order |
| `evidence.beforeDatabase`, `afterDatabase`, `change` | variant database names, the DDL or the before/after SQL of the N+1 fix |
| `evidence.statements` | per replayed statement: executable SQL, number of parameter sets, how each parameter was obtained, rewrites and caveats, SHA-256 of the synthesized values |
| `evidence.beforeWorkload`, `afterWorkload` | probe of one execution: statements, child statements, rows, child-id digest |
| `evidence.notes`, `startedAt`, `finishedAt` | caveats found during the run (e.g. different row counts between index variants) |

Synthesized values themselves are not part of the result: they come from the snapshot, which may contain personal data, and the result is stored in the metadata database (NFR4). The digest shows whether two verifications used the same values.

## Tests
```bash
./mvnw -pl qopt-replay -am test      # unit tests, no Docker
DOCKER_HOST=unix://$HOME/.colima/default/docker.sock \
TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock \
./mvnw -pl qopt-replay -am verify    # plus ReplayIT on Docker
```
- `ColumnInferenceTest`: PetClinic statements (owner search with masked `escape ?` and paging, visits child statement), joins, aliases, `BETWEEN`, `IN`, reversed comparisons, schema-qualified and quoted names; 13 refusal cases.
- `ParameterSynthesizerPlanTest`, `LikePatternsTest`: refusals (pagination without value, placeholder/shape mismatch, unresolved, leading wildcard, non-contiguous shapes), fixed values, NULL shapes, prefix lengths per bucket, escaping.
- `MeasurementProtocolTest`: n < 10 rejected, ADR defaults, interleaving deterministic for a seed and balanced per pair, repetition calibration, latency accounting (real clock and fake clock), the runner's phases and order with fake executors.
- `NPlusOneSqlTest`: batch template derivation and `IN (?)` expansion, input validation of the change records.
- `ReplayIT` (about 30 s): a PetClinic-shaped database (`src/test/resources/petclinic-shaped.sql`: PetClinic tables and indexes, 60,000 seeded owners, 2-4 pets each, 0-6 visits per pet) is generated in a throwaway container and dumped with `pg_dump -Fc`; each test works from that file only, in its own snapshot container.
  - Index: owner search and count with prefix `LIKE` on `owners.last_name`, with and without `text_pattern_ops`; asserts ratio below 1, run and statement counts, evidence (applied limits, image digest, settings, collation `en_US.utf8`, order from the seed), the index in the after-plan, the read-only analysis copy.
  - N+1: pets of one owner, visits per pet, latency 0.2 ms; asserts more than one child statement before and exactly one after, same child-id digest and rows, statement counts per run, injected latency per run.
  - Isolation: a workload that inserts, updates and deletes inside the protocol leaves the variant checksum (count and md5 of all `visits` rows) unchanged; a committed index and delete in one variant do not reach the template or a later variant; after `close()` Docker no longer lists the container; a new container from the same file has neither the variant databases nor the index.

The measured numbers of the ITs are reported with command, commit and date in the pull request and in `LOG.md`; they are single runs on a laptop and only demonstrate that the protocol works.

## Limitations
From ADR 0005, plus those of this implementation:
- Synthetic parameters may differ from the production distribution of values and selectivity. A LIKE prefix length is chosen from a coarse length bucket (`'%'` and `'Abc%'` both fall into `UP_TO_8`), so the prefix length is a recorded assumption that changes the effect size.
- Columns of different tables are sampled independently, so a join predicate on two tables can select no rows.
- The N+1 after-variant is an SQL-level equivalent (`IN (...)`); Hibernate hydration and the exact SQL of the real fix are not measured.
- N+1 child ids come from the parent result on the snapshot, so the child statement count follows the snapshot data, not the counts captured in the application.
- The per-statement latency is a model of network cost, not a measurement; it changes the N+1 effect size and is stored with the result. Parking overshoots the deadline (recorded as waited latency).
- Runs are rolled back: commit cost is not measured. SELECT-only replay ignores the write overhead of an index (US4.4, Should).
- Column inference is a lexer with simple rules, not a SQL parser; nested scopes are flattened. Anything outside the supported forms is refused, not guessed.
- Laptop and Docker noise: many verdicts may be `INCONCLUSIVE` (ADR 0006); the IT does not assert the verdict.
- The platform container needs the Docker socket (ADR 0007).
