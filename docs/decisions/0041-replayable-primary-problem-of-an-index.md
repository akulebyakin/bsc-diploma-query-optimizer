# ADR 0041: The primary problem of an index recommendation is one a verification can replay

- Status: accepted (coding role; amends ADR 0034, which the owner reviews with the pull request)
- Date: 2026-11-30

## Context
ADR 0034 made one `CREATE_INDEX` recommendation per project and DDL. Its primary problem is the one with the largest
total time, and the primary problem's statement is `before_sql`, the statement a verification replays.

The CI system test then failed on `main`. In the PetClinic data, two full scans on `owners` get the same index:

- the list statement, which takes more time;
- the count statement.

The recorded executions of the list statement carry one parameter shape more than the statement has placeholders,
because the collector masks the inline `ESCAPE` literal. The replay refuses such a statement: "an inline literal
masked by the collector cannot be restored" (`ParameterSynthesizer.plan`). So after ADR 0034 every verification of
this index ended REFUSED. Before ADR 0034 it was a separate recommendation of the count statement, and its
verification was DONE.

## Options
| Criterion | A. Keep the largest total time | B. Largest total time among replayable statements, else among all | C. On refusal, replay a linked problem's statement |
|---|---|---|---|
| Verification of the index | REFUSED whenever the most expensive statement cannot be replayed | DONE when any linked statement can be replayed | DONE, but the measured statement differs from `before_sql` |
| Evidence | Consistent, but nothing is measured | `before_sql` is the measured statement, as before | Evidence and `before_sql` disagree |
| Where | Nothing | Worker analysis, one query per index draft | Worker verification |

## Decision
Option B. The worker chooses the primary problem of each DDL as follows:

- among the drafts whose statement is replayable, the one with the largest total time;
- if none is replayable, the one with the largest total time, as before.

A statement counts as replayable when its placeholders match the parameter shapes of its most frequent recorded
execution, the newest on a tie. These are the shapes the verification reads (`ReplaySpecs`), and this is the first
check the replay makes. `AnalysisRepository.replayable` does that check with the shared `ColumnInference` of
`qopt-replay`.

## Consequences
- An index that several problems share is measured on a statement that can be replayed. In the PetClinic data that
  is the count statement, and the list statement is linked.
- The measured statement is no longer always the most expensive one. This adds to the limitation of ADR 0034: only
  the primary problem's statement is measured.
- The check covers the placeholder count only. A statement can still be refused later, for example for a parameter
  whose column cannot be inferred; that stays a REFUSED verification with its reason.
- Existing recommendations change their primary problem on the next analysis run, through the upsert of ADR 0034.
  No migration is needed.
