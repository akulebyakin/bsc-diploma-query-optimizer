# ADR 0108: A test result compares the whole request, query by query

- Status: accepted
- Date: 2026-12-28
- Amends ADR 0043 (plans side by side) and ADR 0069 (tab "Plans")

## Context
For an N+1 fix the result showed the plan of one child statement next to the plan of the batch. One batch costs more
than one small child statement, so a fix that is several times faster looked worse. What the request gains is that the
batch replaces all of its child statements, and nothing on the page showed that.

## Options
| Criterion | Times of `EXPLAIN ANALYZE` | Separate timed run | Time per query inside the measured runs |
|---|---|---|---|
| Same runs as the verdict | no | no | yes |
| Network and reading of rows included | no | yes | yes |
| Effect on the measured time | none | none | one clock reading per statement |

## Decision
| Part | Choice |
|---|---|
| Measuring | In the measured runs. The time of a statement lasts from the call before it to the next statement, so the times add up to nearly the wall time; warm-ups are left out |
| Storage | `verification_run.evidence`: `beforeQueries`, `afterQueries` (`label`, `sql`, `statements`, `nanos` of one workload execution). No migration; the SQL has placeholders, never values |
| API | `VerificationResult.queries` (0.22.0). Each time is the query's share of the median request, so the rows add up to the medians of the verdict |
| Page | Tab "What changed": each query with runs, time and bar, then the total; the PostgreSQL plans closed below. One scale for all bars; the colour follows the verdict, so a slower fix looks slower |

## Consequences
- Only the replayed queries are listed. The other queries of a page are not replayed, and their times in the application
  cannot be added to times on a copy; the page says so behind the "i".
- Results stored before this change have no such numbers and show the plans alone.
- The clock reading counts for both variants, and more often for the one with more statements: tens of nanoseconds
  against a round trip of tens of microseconds or more.
