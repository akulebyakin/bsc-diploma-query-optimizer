# ADR 0044: Record EXPLAIN (ANALYZE, BUFFERS) after the measured runs

- Status: accepted (coding role, on the owner's decision of 2026-12-03 after the front-end review; the owner reviews it
  with the pull request)
- Date: 2026-12-03
- Amends: ADR 0012 (replay protocol), ADR 0043 (actual time per node)

## Context
ADR 0043 shows the plans before and after a change as trees and leaves actual time per node open: the replay records
`EXPLAIN (FORMAT JSON)`, which has estimates only. The owner decided to record actual time.

`EXPLAIN ANALYZE` executes the statement. Constraints:

1. The replay runs only `SELECT` statements (ADR 0005, `Workloads.requireSelect`), and every explain runs in a
   transaction that is rolled back (`JdbcRunExecutor`), so executing them changes no data in the copies.
2. The verdict rests on the measured runs (ADR 0006, ADR 0012). An extra execution before them warms the cache of one
   variant and could change the first measured runs.
3. Timing every node adds overhead (`clock_gettime` per row and node); actual times in a plan are larger than in the
   measured runs and are not comparable with them.

## Options
| Criterion | A. Keep `EXPLAIN` (estimates) | B. `EXPLAIN ANALYZE` before the measured runs (where `EXPLAIN` runs now) | C. `EXPLAIN (ANALYZE, BUFFERS)` after the measured runs |
|---|---|---|---|
| Actual time and rows per node | No | Yes | Yes |
| Can change the measured runs | No | Yes, warms the cache of each variant once more | No |
| A failed explain | Refuses the verification before measuring | Same | Measurement already done; must not be lost |
| Buffers (shared hit / read) per node | No | Optional | Yes: shows whether the after-plan reads fewer pages |

## Decision
Option C.
- After the measured runs, each variant records `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` of every replayed statement
  with the first parameter set, in a rolled-back transaction, as before. The plan has estimates, actual time, actual
  rows, loops and shared buffers per node.
- The probe still checks the workload before measuring. An explain that fails after measuring (other than a lost
  connection) does not refuse the verification: the plans are left out and a note says why.
- The SPA shows actual time, rows, loops and buffers when a plan has them, and says that they come from one
  instrumented execution after the measured runs, with timing overhead, and are not the measured times.

## Consequences
- A verification result explains a verdict per node: which scan read fewer pages and spent less time.
- The plan is that of a warm cache (after the measured runs), which matches the measured runs better than a cold one.
- One more execution of each statement per variant: for the replayed plans of one or two levels the added time is
  small against the measured runs.
- Verifications stored before this change keep their estimate-only plans; the page shows no actual time for them.
