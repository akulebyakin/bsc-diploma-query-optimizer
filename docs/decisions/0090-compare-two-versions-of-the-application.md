# ADR 0090: Compare two versions of the application

- Status: proposed
- Date: 2026-12-26
- Amended by: ADR 0098

## Context
A verification proves one suggested change: its SQL is replayed on a database copy (ADR 0005). Most changes a developer
makes are ordinary code, often without a suggestion, and touch several queries at once. For them the platform could not
say whether the new version of the application is faster. The runs of both versions were recorded, but no run knew
its version.

This ADR covers the first step: comparing runs that were recorded anyway. Starting both versions under equal
conditions is a later step with its own ADR.

## Options
| Question | Chosen | Rejected |
|---|---|---|
| Which version a run belongs to | the application says it: `qopt.app-version`, default `spring.application.version` | split by time of deployment: wrong while both versions run |
| What is compared | the same endpoint, job, activity or listener in both versions | one average of all: a slow page hides behind fast ones |
| What decides | whole time of a run; time in the database only where nothing else was measured | database time: moving work from SQL into Java would look like a gain |
| Verdict | interval of ADR 0074 on the ratio of times | difference of medians: no answer to "is it noise" |
| Name of the evidence | `MEASURED_IN_USE` or `TWO_TEST_RUNS` | "Verified": data, load and machine can differ between the versions |

## Decision
- Protocol: optional `EventBatch.appVersion`, at most 100 characters; the protocol version stays 1. Storage (V43):
  `request_event.app_version`, empty for older collectors.
- API: `listVersions` and `compareVersions`. Statements, database time and whole time per run, each with its ratio.
- A verdict needs 20 runs in each version; with fewer there are figures and no verdict. The newest 1,000 runs count.
- Statements per run count as fewer or more from a difference of 10 %, as in ADR 0065.
- Slower work comes first; work that only one version ran comes last.
- Runs of tests and normal runs are never mixed.

## Consequences
- **Not a proof.** The interval covers noise between runs, not a different load, data or machine. Runs of one process
  also depend on each other, so the interval is narrower than it should be.
- The comparison says nothing about whether the result is still the same.
- Update the platform before the applications: an older ingest answers 400 to the new field.
- An application without a version, or one that keeps the same version between builds, cannot be compared.
