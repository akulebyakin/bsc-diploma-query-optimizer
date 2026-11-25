# ADR 0028: The migration module does not depend on application code

- Status: accepted (architecture role under the owner's delegation, 2026-11-25; the owner reviews it after the fact)
- Date: 2026-11-25
- Relates to: ADR 0017 (migration job `qopt-migrate`), AGENTS.md "applied migrations are never edited"

## Context
Step B2 of `docs/backend/implementation-plan.md` moves the Flyway migrations from `qopt-platform` into the new module
`qopt-migrate`. One migration is Java: `V7_1__normalize_workload_data` (issue #45) computes the fingerprint of every
stored SQL text. It called `Fingerprints.normalize` and `Fingerprints.of` from `qopt-platform`
(`io.github.akulebyakin.qopt.platform.analysis`). `qopt-platform` now depends on `qopt-migrate` for its migrations,
so `qopt-migrate` cannot depend back on it, and after step B11 the class moves to `qopt-worker`, which the migration
job must not need either. A migration that calls live application code also changes its result whenever the analysis
changes, although Flyway never runs it again on databases that already have it.

Flyway stores no checksum for a Java migration unless the class overrides `getChecksum()`; `V7_1` does not, so its
row in `flyway_schema_history` has a NULL checksum and Flyway's validation does not see a change of its code.

## Options
| Criterion | A. Frozen copy of the two functions inside `V7_1` | B. Move `Fingerprints` to `qopt-service-commons` | C. Keep `V7_1` in `qopt-platform` |
|---|---|---|---|
| `qopt-migrate` runs alone (ADR 0017) | Yes | Yes | No: the job would miss V7.1 |
| Business logic in commons (ADR 0017 forbids it) | No | Yes | No |
| Result of V7.1 fixed once applied | Yes | No: follows later analysis changes | No |
| Code duplication | About 25 lines | None | None |
| What the migration computes | Unchanged | Unchanged | Unchanged |

## Decision
Option A. `V7_1` keeps a private copy of the fingerprint text (`fingerprintText`: collapse whitespace, lower case
outside double-quoted identifiers, `IN (?, ..., ?)` as `in (?)`) and its existing `sha256`, exactly as
`Fingerprints.normalize` and `Fingerprints.of` were when the migration was applied. The SQL migrations are moved with
`git mv` and not changed, so their checksums stay the same. The Java change is the only code change to an applied
migration, and it does not change what the migration computes:
- `V7_1FingerprintTest` (qopt-platform, property-based, fixed seed) checks that the copy and `Fingerprints` give the
  same text and hash;
- `V7_1FingerprintTextTest` and `WorkloadDataMigrationIT` (qopt-migrate) check the copy on examples and on a database
  at V6 with more than one JDBC batch of texts, and that the V7.1 row has no checksum.

## Consequences
- `qopt-migrate` has no dependency on any service; it can be built, tested and run as its own job.
- If the analysis ever changes its fingerprint rule, `V7_1FingerprintTest` fails. That is intended: such a change needs
  a new migration that recomputes stored fingerprints, not an edit of V7.1.
- The rule "applied migrations are never edited" is read as "an applied migration never computes something else";
  this ADR is the record of the one exception to "never touch the file".
