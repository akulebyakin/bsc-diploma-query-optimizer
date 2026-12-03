# ADR 0043: Execution plans as trees with the changed nodes marked

- Status: accepted (coding role, front-end review recommendation 2, 2026-12-02; the owner reviews it with the pull
  request)
- Date: 2026-12-02
- Amends: ADR 0012 (what the result of a verification shows), contract 0.7.0 of ADR 0021
- Amended by: ADR 0044 (the replay records `EXPLAIN (ANALYZE, BUFFERS)` after the measured runs, so new plans have
  actual time)

## Context
The front-end review (2026-12-02) asks to show the plans before and after a change as trees, to mark the nodes that
changed, and to give the estimated cost and the actual time of a node where they are available.

What the platform has today:

1. The replay records `EXPLAIN (FORMAT JSON)` of every replayed statement on both variants, after the probe and
   before the measured runs (`Verifier`, evidence keys `beforePlans` and `afterPlans`: lists of `label`, `sql`,
   `json`). For an index change the list has one entry per statement (`statement 1`, ...); for an N+1 fix it has
   `parent` and `child` before, `parent` and `batch` after (ADR 0035).
2. The API sends only the first entry of each list as `planBefore` and `planAfter`, and the SPA prints the text. For an
   N+1 fix the first entry is the parent statement, which the change does not touch: the two plans shown are the same
   and the plan that changed (child to batch) is not shown at all.
3. `EXPLAIN` runs without `ANALYZE`: a plan has estimated costs and rows, no actual time.
4. The mock API of the SPA sends plans as `EXPLAIN` text, while the real API sends JSON, so the demo does not show what
   a user sees.

## Options
Which plans the API sends:

| Criterion | A. Keep the first plan | B. All recorded plans, paired before/after by position | C. Pair by label |
|---|---|---|---|
| N+1 fix shows the plan that changed | No | Yes (child with batch) | Needs a mapping `child` to `batch` |
| Index change | Statement 1 only | Every statement | Every statement |
| Contract | Unchanged | New field, old fields deprecated | Same as B |

Where the tree and the comparison are computed:

| Criterion | A. API (Java) | B. SPA (TypeScript) |
|---|---|---|
| Stored data stays the raw `EXPLAIN` text | Yes | Yes |
| Contract carries a plan-tree schema | Yes (large, versioned) | No (the plan stays a string) |
| A change of the comparison needs a new API version | Yes | No |

How nodes are matched:

| Criterion | A. By position (same path of child indexes) | B. Tree edit distance |
|---|---|---|
| Explainable in one sentence | Yes | No |
| Effort | Small | Large |
| A node inserted above others | Marks the inserted node and its subtree as changed | Finds the inserted node only |

Actual time per node:

| Criterion | A. Show it when the plan has it | B. Run `EXPLAIN ANALYZE` in the replay now |
|---|---|---|
| Change to the replay and the evidence | None | New execution before the measured runs; changes cache state and the replay protocol (ADR 0012) |
| Available today | No (plans have no `ANALYZE`) | Yes |

## Decision
- **Plans: option B.** `VerificationResult.plans` (contract 0.8.0) is a list of pairs `{label, sqlBefore, sqlAfter,
  before, after}`, the i-th recorded plan before with the i-th after; a side without a plan is null. The label is the
  before-label, or `before-label -> after-label` when they differ (`child -> batch`). `planBefore` and `planAfter`
  stay, marked deprecated, with their meaning unchanged.
- **Tree and comparison in the SPA (option B)**, from the JSON text: a node shows its type, relation, alias, index,
  join type, estimated startup and total cost, estimated rows, and the conditions (`Filter`, `Index Cond`,
  `Hash Cond`, `Join Filter`, `Recheck Cond`, `Merge Cond`, `Sort Key`, `Group Key`). Actual time, actual rows and
  loops are shown when the plan has them (option A for time); today it never has.
- **Matching by position (option A).** Two nodes are the same when they sit at the same path of child indexes and have
  the same type, relation, index and join type. A node is marked "Changed" when the other plan has a different node at
  its path, "Only before" or "Only after" when the other plan has none, and "Same" otherwise. A changed cost or row
  estimate of the same node is shown as a difference, not as a changed node. The mark is text, not only colour.
- The raw JSON stays available behind "Show JSON". A plan that is not JSON (older evidence, a mock) is shown as text.
- The mock API sends plans in the shape the real API sends (`EXPLAIN (FORMAT JSON)` text).

## Consequences
- An N+1 result shows the child statement before and the batch after, which is the plan that explains the verdict.
- The comparison is a reading aid, not evidence: the verdict still rests on the measured runs (ADR 0012). A plan is
  that of the first parameter set only, so a plan can differ for other parameter values; the page says so.
- Matching by position over-marks a plan where a node is inserted above others (e.g. a `Sort` above a scan); the
  subtree under it is marked changed although the scan is the same. Tree edit distance is not worth the effort for
  plans of one or two levels, which are what the platform replays.
- Actual time per node needs `EXPLAIN ANALYZE` in the replay; that is a change of the replay protocol and stays open.
- Contract 0.8.0, server, mock, client types and tests change together (ADR 0021).
