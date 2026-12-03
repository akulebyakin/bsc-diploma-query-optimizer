# ADR 0026: Verification scenario documents

- Status: accepted (design, owner, 2026-11-25); implementation after the back-end review (2026-12-10)
- Date: 2026-11-25
- Deciders: owner; architecture role
- Level: Thesis and System. Extends ADR 0005 (replay design); does not change its protocol.

## Context
A verification today is defined by a few parameters (snapshot, workload window, repetitions, latency) plus platform
configuration. Users of other applications need to describe what to replay and how values are generated without
changing code, and every verdict must be reproducible from stored evidence (ADR 0005, ADR 0006). The experiment
scripts (Exp.2, Exp.3) need the same mechanism without the web interface.

## Options
| Criterion | A. Versioned scenario document (JSON/YAML with a JSON Schema) | B. More request parameters | C. Scripted SQL per application (ADR 0005 option B) |
|---|---|---|---|
| Users configure without code | Yes | Partly | No |
| Reproducible (stored with the run) | Yes, by version | Partly | Yes |
| Runnable headless (CI, experiments) | Yes | Through the API only | Yes |
| Keeps trace replay (ADR 0005) | Yes | Yes | No |

## Decision
Option A.
- A scenario document per project, validated by a JSON Schema kept in the repository; versions are immutable; each
  `verification_run` references the scenario version it used (new table and migration when implemented).
- Content: snapshot; workload selection (endpoints, time window, statement filters); parameter rules per column
  (sample from the copy, fixed list, distribution, prefix pattern), overriding the shape-guided default; warm-up runs,
  repetitions (at least 10), interleaving seed, synthesis seed; per-statement latency; container CPU and memory limits
  and PostgreSQL settings; the neutral margin of the verdict (default [0.95, 1.05], ADR 0006).
- A default scenario is generated from the captured workload, so a user who writes nothing gets today's behaviour.
- Editable in the web interface (schema-driven form) and through the API; runnable headless with the same engine
  (`qopt-replay` command line) for experiments and users' CI.

## Consequences
- Verdicts become reproducible from the stored scenario version, seeds and snapshot hash.
- Free parameter rules allow a user to bias the workload; the stored scenario makes this visible in the evidence.
- Needs a schema, a migration, API operations, a form in the SPA and tests; planned after the review.

## Amendment 2026-11-30: stage 1 implemented (task T2)
Implemented in module `qopt-scenario` (Java 17, no Spring), user documentation in `docs/scenarios/README.md`:
- **Schema version 1** (`qopt-scenario/src/main/resources/scenario.schema.json`, JSON Schema 2020-12): snapshot file,
  the change (index with its statements, or N+1 fix with parent, child, parent key, batch form and size), measurement,
  synthesis, container and verdict settings. Every optional member has the default of ADR 0005 and ADR 0006; unknown
  members are refused. Documents are validated with `networknt/json-schema-validator` (Jackson 2, inside this module
  only; the services keep Jackson 3), then resolved into the settings of qopt-replay and qopt-verdict, whose own checks
  run as well.
- **Headless runner**: `java -jar qopt-scenario-*-exec.jar validate|run`, the same `Verifier` as the verification job,
  a result document with the SHA-256 of the scenario text, the verdict, every run time and the evidence.
- **Every verification stores its scenario** in `verification_run.evidence -> 'scenario'`, built by the worker from
  what it replayed, so a stored verdict can be rerun headless with the same settings and seeds; the tests read it back
  with `ScenarioReader`.

Deferred to stage 2 (not started): scenario versions per project with a table and a migration, the API operations
and the schema-driven form, parameter rules per column (fixed list, distribution, prefix pattern) beyond fixed values
per parameter index, and a default scenario generated from the captured workload without a verification. Stage 1
covers the experiments (Exp. 2, Exp. 3) and reproducibility; stage 2 is what lets a user edit a scenario in the web
interface.

## Amendment 2026-11-30: stage 2 (ADR 0042)
Scenario versions are stored per suggestion (migration V23), not per project: a version must describe its
suggestion's change, so that its verdict stays evidence for that suggestion. API operations `listScenarios` and
`createScenario`, `startVerification.scenarioVersionId`, and a JSON editor in the Verify form are implemented; the
draft to edit is the scenario of the suggestion's last verification. Still open: parameter rules per column, a
scenario generated from the captured workload without a verification, a form generated from the schema.
