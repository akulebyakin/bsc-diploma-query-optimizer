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
