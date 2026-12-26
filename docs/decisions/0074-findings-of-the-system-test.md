# ADR 0074: Evidence, verdict rule and replay after the system test

- Status: accepted (owner's request to fix all findings, 2026-12-25)
- Date: 2026-12-25
- Amended by: ADR 0085 (eager associations, lead finding)
- Amends: ADR 0006 and ADR 0070 (verdict rule), ADR 0064 (mapping checks), ADR 0005 (replay image), ADR 0019 (first
  administrator)

## Context
The owner tested qopt (commit `9503a02`) and reported 22 defects (issues #366-#387,
[defect log](../testing/qa/06-defect-log.md)). Most are wrong texts or missing checks. The decisions below change a rule.

Repeated verifications of one index with almost no effect gave different verdicts. Two rules caused it:
- an interval just beside 1 (such as 1.01 to 1.04) was `degrades`, although the change is within the neutral zone;
- the CV gate came first, so more runs, which narrow the interval, could not end an `inconclusive` result.

## Options for the verdict
| Criterion | A. Keep ADR 0070 | B. Compare the interval with the neutral zone, keep the gate | C. Compare with the neutral zone, no gate |
|---|---|---|---|
| Interval 1.01 to 1.04 | `degrades` | `neutral` | `neutral` |
| CV 12%, 150 runs, no effect | `inconclusive` | `inconclusive` | `neutral` in 1,799 of 2,000 |
| CV 30%, 10 runs, no effect: false verdicts | 1 of 2,000 | 1 of 2,000 or fewer | 42 of 2,000 (2.1%) |
| Constants | 0.95, 1.05, 0.10, 0.80, 1.25 | the same | 0.95, 1.05 |

## Decision
**Verdict: option C.** The first line that applies:

| 95% interval of after / before | Verdict |
|---|---|
| entirely below 0.95 | `improves` |
| entirely above 1.05 | `degrades` |
| entirely within 0.95 to 1.05 | `neutral` |
| anything else | `inconclusive` |

The baseline CV is still reported, with its limit of 10%, as a remark on the machine.

| Subject | Decision |
|---|---|
| Share of time | NULL = not measured, never 0%. Mapping checks take the share of the query they are attached to |
| Same query, several findings | the finding closest to the cause leads (`lead_problem_id`); the list groups the others under it |
| Eager association | reported only with a load that the association caused: a join from its owner, or a read right after the owner |
| Pagination in memory | the count and the query need the same table and filter; a query for a list of ids is not a page |
| Index suggestion | none when the filter converts the column, or when about a quarter of the table or more matches |
| Place in code | the caller, not a base class shared by repositories |
| Measured times | time of one request; a run repeats the request, and the count is shown |
| Round trip | an empty query is timed before the runs; a note is added when it is a large part of the faster variant |
| Replay image | pinned per major version of the copy (16, 17, 18), else the next pinned version; the result shows both versions |
| Seeds | below 2^53, so a browser shows them exactly |
| First administrator | gets all four roles: a new installation has nobody else to verify and decide |

## Consequences
- **The rule was chosen after seeing results.** Stored verdicts do not change. The new rule applied to the runs of
  2026-12-22 is in the [evaluation](../experiments/evaluation/README.md#verdicts-under-the-rule-of-adr-0074).
- An improvement of less than 5% is never `improves`.
- KPI3 "harmful" (interval entirely above 1.05) is now the same condition as `degrades`.
- Precision of Experiment 1 with the stricter mapping checks: 0.833 (0.825 before), recall 44/44 as before (third run).
- Migration V32 changes two views and makes `share_of_endpoint_time` nullable.
- Lazy loads outside a transaction are not listed per endpoint: the collector does not send transaction data.
