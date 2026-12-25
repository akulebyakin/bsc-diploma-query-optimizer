# Verification scenarios

A scenario is a JSON document that says what to replay on a database copy and how (ADR 0026). The verification job
and the headless runner use the same engine (`qopt-replay`, ADR 0005) and the same verdict (`qopt-verdict`, ADR 0006),
so a scenario run on the command line gives the result the platform would give with the same settings.

- Schema (version 1): [`qopt-scenario/src/main/resources/scenario.schema.json`](../../qopt-scenario/src/main/resources/scenario.schema.json),
  JSON Schema 2020-12.
- Examples: [`examples/`](examples/), both run against PostgreSQL 18 by `ScenarioRunIT`.
- Every verification stores its own scenario in `verification_run.evidence -> 'scenario'`, so a stored verdict can be
  rerun headless with the same settings and seeds.

## Content
| Member | Required | Meaning | Default |
|---|---|---|---|
| `schemaVersion` | yes | Always `1` | - |
| `name` | no | Label | - |
| `snapshot.file` | yes | `pg_dump -Fc` file name (no path) in the folder given with `--snapshots` | - |
| `change` | yes | `CREATE_INDEX` with `ddl` and the replayed `statements`, or `N_PLUS_ONE_FIX` with `parent`, `childSql`, `parentKey`, `batchForm`, `batchSize` | - |
| `statements[].sql`, `parent.sql`, `childSql` | yes | Normalized `SELECT` with `?` placeholders, as the collector records it | - |
| `statements[].shapes` | yes | Shape of each parameter as the collector records it (type, length class, wildcards), never a value | - |
| `statements[].fixedValues` | no | Values for some parameter indexes instead of synthesis, e.g. `{"2": 50}` for a page size | none |
| `parentKey` | yes (N+1) | `{"label": "id"}` or the foreign key `{"childTable", "fkColumn", "parentTable"}`, resolved on the copy (ADR 0035) | - |
| `batchForm`, `batchSize` | no | `ANY_ARRAY` (Hibernate's form on PostgreSQL) or `IN_LIST`; largest ids per batch, 0 for all | `ANY_ARRAY`, 0 |
| `measurement` | no | `warmupRuns`, `measuredRuns` (at least 10), `orderSeed`, `latencyMs`, `minRunMs`, `maxRepetitions` | 3, 10, fixed seed, 0, 50, 1000 |
| `synthesis` | no | `seed`, `parameterSets`, `rowLimit`, `rowOffset`, `arrayElements` | fixed seed, 10, 20, 0, 16 |
| `container` | no | `image` pinned by digest, `cpus`, `memoryMb` | the version of the copy (16, 17 or 18), 2, 2048 |
| `verdict` | no | `neutralLower`, `neutralUpper`, `cvLimit` | 0.95, 1.05, 0.10 (`cvLimit` is only reported, ADR 0074) |

Unknown members are refused, so a typing error cannot silently fall back to a default.

## Run
Build the command line once:

```bash
./mvnw -pl qopt-scenario -am package -DskipTests
```

Check a document:

```bash
java -jar qopt-scenario/target/qopt-scenario-0.1.0-SNAPSHOT-exec.jar validate docs/scenarios/examples/petclinic-owner-prefix-index.json
```

Run it against a folder that holds the copy (Docker is needed; the copy is restored into a fresh container):

```bash
java -jar qopt-scenario/target/qopt-scenario-0.1.0-SNAPSHOT-exec.jar run docs/scenarios/examples/petclinic-owner-prefix-index.json --snapshots /path/to/copies --out result.json
```

Rerun a stored verification (its scenario, from the platform database, as `app_admin` or another role that reads
`verification_run`):

```bash
psql "$QOPT_DB" -Atc "select evidence -> 'scenario' from verification_run where id = 42" > scenario.json
```

Exit codes: 0 done (or valid), 1 invalid scenario or usage, 2 refused (the change cannot be replayed honestly, or the
copy is missing), 3 the run failed. The result document holds the SHA-256 of the scenario text, the verdict with its
inputs, every measured run time, the statements per run and the replay evidence; it never holds synthesized values,
only their digests.

## Stored versions (ADR 0042)
A user stores an edited scenario as a version of a suggestion (`POST /api/v1/suggestions/{id}/scenarios`, or "Edit
scenario" in the Verify form) and starts a verification from it (`scenarioVersionId` of `startVerification`). The
starting point is the scenario of the suggestion's newest finished verification (`GET .../scenarios`, field
`draft`). A version must describe the suggestion's change: the same kind, index DDL and replayed statement, or the
same child statement, parent statement, parent key, batch form and batch size of an N+1 fix. Editable are `name`,
`measurement`, `synthesis`, `container`, `verdict`, parameter `shapes` and `fixedValues`; `snapshot.file` is replaced
by the copy chosen at the start. Versions are never changed. The verification's evidence holds the scenario it ran and
`scenarioVersionId`.

## Not yet
- Parameter rules per column (fixed list, distribution, prefix pattern). Today a parameter is synthesized from the
  copy by its shape, or fixed by index with `fixedValues`.
- Generating a scenario from the captured workload without a verification: the first verification of a suggestion
  runs with the defaults, and its scenario is the draft for the next.
- A form generated from the schema; the web interface edits the JSON.
