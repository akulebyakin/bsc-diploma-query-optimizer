# ADR 0093: Run both versions under equal conditions

- Status: proposed
- Date: 2026-12-26

## Context
Runs that were recorded anyway show how two versions behaved, not which one is better: data, load and machine can
differ (ADR 0090). A proof needs both versions to do the same work, on the same data, at the same time, and to give the
same result.

## Options
| Question | Chosen | Rejected |
|---|---|---|
| What runs | the container images of both versions, unchanged | replaying the SQL (ADR 0005): sees no change in Java code |
| Where | a command line for a developer's machine or a CI job | the platform server: it would run foreign code next to the data of all projects |
| Noise between two processes of the same code | the old version runs twice; the new one must differ from both | one process each: a JVM that compiled differently looks like a change |
| Short scenarios | one that only reads is started several times per run, until a run lasts 500 ms; the fastest and the slowest tenth of the starts do not count | one start: a request of 2 ms is mostly noise |
| Order | rounds, random order in each | first all runs of one version: a machine that slows down decides |
| Database before each run of a scenario that writes | dropped and cloned from a template after the migrations of each version | undo by SQL: misses sequences, statistics and dead rows |
| Version that waits | its container is paused | running: its scheduled jobs take time from the other |
| Compare results | digests of values, sums of row hashes in the database | storing responses and rows: personal data in a report |

## Decision
```mermaid
flowchart LR
  C[qopt-compare] -->|starts the scenario| R[relay]
  subgraph closed network
    R --> B[old version]
    R --> K[old version again]
    R --> A[new version]
    B & K & A --> D[(PostgreSQL,<br/>one copy each)]
  end
  B & K & A -->|queries, times,<br/>calls to fake services| R --> C
```

- Module `qopt-compare`, document `comparison.schema.json` (version 1), usage in `docs/comparisons/README.md`.
- **Start of the scenario:** a command (for example an existing test), an HTTP request, a Kafka message, or waiting for
  a scheduled job. The time is that of the named run, as the collector reports it.
- **Same next id:** before the first run every sequence gets the same position in all three copies. Otherwise a job that
  ran once more in a version that starts slowly would give its later rows other ids, which looks like another result.
- **Verdict:** the rule of ADR 0074 on the range that covers both intervals, new against old and new against old again.
  Runs are compared within their round, so a drift of the machine over the rounds cancels out.
- **Self-check:** if the old version differs from itself, the answer is "too noisy" and nothing else.
- **Result:** response, database changes, calls to fake services and Kafka messages of the first runs. A field that
  already differs between runs of the old version is listed as not compared. Any other difference gives "Different
  result", whatever the speed.
- **Network:** no way out except the relay, which leads only to the comparison itself. Fake services always have a delay,
  because without one a needless call costs nothing.
- **Report:** evidence `VERIFIED_IN_A_TEST`; names of differing fields and SQL without values, no response and no row.
- **Several scenarios, CI:** one call runs several documents against two images; the exit code fails a pipeline when
  one is worse. Scenarios are never averaged.
- **Platform:** `--upload` sends the report without responses and rows to `POST /api/v1/ingest/version-tests` (project
  key, table `version_test`, V43). The page Versions shows the newest test per scenario as "Verified in a test".
- **Not tested:** recorded work of the project that sends a changed statement (same fingerprint) and has no test.

## Measured
One version compared with itself ten times (HTTP request of about 0.9 ms, 30 rounds of 427-500 starts, 4 cores,
2026-12-26). Goal: "No difference" at least 9 times.

| | Result |
|---|---|
| Verdict | "No difference" 10 of 10 |
| Ratio new / old | 0.990-1.014 |
| Widest range of the ten | 0.973-1.045, inside 0.95-1.05 |

Runs of 200 ms without dropping starts gave "No difference" in only 2 of 3.

## Consequences
- The platform starts no containers. Running comparisons on the qopt server would need a decision of its own.
- The answer holds for the tested scenario, data and limits only.
- An application must take its database address and login from the environment, and contain the qopt
  starter.
- Three processes of the application and a database have to fit into the memory of the machine.
- Side effects outside the database, the fake services and Kafka (files, Redis) are not compared.
