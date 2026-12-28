# ADR 0103: A running verification reports its progress, and one without a worker ends

- Status: accepted
- Date: 2026-12-28
- Amends ADR 0012 (no lease) and SCR-08

## Context
A tester saw "Step 0 of 4" for a whole verification: the worker stored nothing between the claim and the verdict. The
same page would have stayed "Running" for ever after a restart of the worker, and the suggestion could not be tested
again, because one active job per suggestion is allowed.

## Options
| Criterion | Heartbeat column | Advisory lock of the worker's session |
|---|---|---|
| Writes during a replay | one every few seconds | none |
| Dead worker noticed | after a timeout | when its connection ends |
| Needs a thread beside the replay | yes | no |
| Cost | - | one pooled connection per running job |

## Decision
| Part | Choice |
|---|---|
| Steps | 1 copy; 2 both variants prepared and warmed up; 3 measured runs; 4 plans and verdict. The former steps 2 and 3 ("without", then "with the change") never existed: the runs alternate at random (ADR 0005) |
| Storage | `verification_run.progress_step`, `progress_run` (V49); not audited |
| Writes | by the replay thread between two runs, never inside a measured time; a run at most once a second; a failed write is only logged |
| Lease | `pg_advisory_lock` on a connection of its own for the whole job |
| Sweep | RUNNING for 30 s or more and lock free: `FAILED`, "the worker was stopped while the verification ran". Not queued again, since a replay that kills the worker would do so for ever |

## Consequences
- "Try again" works about a minute after the worker is back (`qopt.verification.worker.poll-interval`).
- A job that a worker of an older version is running when the first new worker starts has no lease and is ended.
- The time left is still not estimated.
