# ADR 0085: Join conditions, one missing index as one cause, and stricter evidence

- Status: accepted (owner's request to fix the findings, 2026-12-25)
- Date: 2026-12-25
- Amends: ADR 0074 (eager associations, lead finding), ADR 0034 (one index suggestion for several problems)

## Context
The system test of 2026-12-25 (DEF-50 to DEF-54, [defect log](../testing/qa/06-defect-log.md)) showed findings that are
true but do not lead to the fix, and findings without a problem.

## Options for grouping by cause
| Criterion | A. Same query only (ADR 0074) | B. Same missing index, all queries | C. As B, but only groups led by a scan or a count |
|---|---|---|---|
| One index, several queries | separate rows | one group | one group |
| Unbounded result or N+1 with a scan | own group | hidden under another query's scan, although the index does not fix it | own group |
| Index on the wrong table | separate row | in the group | in the group |

## Decision
**Option C.** `v_problem_list` (V39) gives such groups one lead: the problem on which the suggestion is verified.

| Subject | Decision |
|---|---|
| Index from a join | when the filter gives no index, the columns of the nearest join condition (or of a correlated subquery) are used. Only if both the lookups and the joined rows are below a quarter of the table; otherwise the reason says so |
| Index on the wrong table | `DUPLICATE_INDEX` names the missing index of the table it is named after, and gets the suggestion of the full scan that needs it |
| Eager association | only a separate read right after the owner counts. A join sends no extra query |
| Constant condition | `UNBOUNDED_RESULT` does not use the plan estimate when the whole filter depends on `? = ?`; counted rows (ADR 0086) still count |

## Consequences
- `leadProblemId` and `sameQuery` keep their names in the API but now also cover the same missing index.
- An eager join that loads data nobody reads is no longer found: the trace cannot show it.
- `? = ?` can also stand for `1 = 1`: such an unbounded query is found only when the collector counted the rows.
- An index named after another table is found only when it duplicates an index of its own table.
- Experiment 1 repeated (fourth run): precision 0.867 (0.833 before), recall 44/44, the same 21 suggestions.
