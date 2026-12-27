# ADR 0062: Activity series and before/after medians in the API

- Status: accepted
- Date: 2026-12-21

## Context
The approved mockups (ADR 0061) show a queries chart over the period, a sparkline per problem and a before→after
comparison of each verified fix. The API did not return these numbers.

## Decision
| Schema | New field | Source |
|---|---|---|
| `ProblemSummary`, `ProblemDetail` | `activity`: statements per bucket, oldest first, zeros included | `statement_event` of the problem's statement and endpoint; of every endpoint when the problem has none |
| `VerificationSummary` | `beforeMedianMs`, `afterMedianMs`, `speedup` (null without a verdict) | `v_verification_summary` view |
| `SuggestionSummary`, `Suggestion` | `beforeMedianMs`, `afterMedianMs` of the last finished verification | `v_verification_summary` view |

| Period | Buckets |
|---|---|
| 24 h (and the detail) | 24 × 1 hour |
| 7 days | 7 × 1 day |
| 30 days | 30 × 1 day |

One grouped query per page (`ProblemSearch.activity`), so the statement count stays flat: list 5, detail 10 (with the trace measures of ADR 0065)
(`ProblemsApiIT`). The "Problem queries" tile sums the rows' series; no separate project series.

## Consequences
- SPA: area chart in the Problems tile, sparkline in the Calls column (hidden below tablet width), dumbbell
  before→after on Verifications and on a tested suggestion, Speedup column and "Why it failed" link.
- Additive change: old clients ignore the fields; `openapi.yaml` and the recorded examples are updated.
