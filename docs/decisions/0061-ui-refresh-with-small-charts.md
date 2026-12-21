# ADR 0061: UI refresh with small charts

- Status: accepted
- Date: 2026-12-21

## Context
After the text cleanup (ADR 0058) the owner asked to refresh the interface a little and add charts. He approved the
mockups ([canvas](https://claude.ai/artifact/9cmKVp9ThfbP3C1Tr8A7wv)) and asked for them to be built one to one,
checked on desktop, tablet and phone. Data the API already returns is used now; charts that need new fields come in a
second change.

## Decision
| Area | Now | Data |
|---|---|---|
| Whole app | faint blue and green glow at the top (Light), sign-in glow and hidden grid (Dark, ADR 0059) | none |
| Main menu | logo mark, accent bar and icon on the current section, counts (Problems as a filled badge) | lists of the three pages (same queries) |
| Problems | tiles "Open problems" (bar by type) and "Verified fixes" (speedup bars); share bar in the type colour; "Calls, 24 h" | `listProblems`, `listSuggestions` |
| Problems, AI | "Explain the top problem" pill at the end of the filter row, replaces the hint banner (ADR 0051) | none |
| Problem details | number tiles (repeat, share, calls or rows), one-request bar chart, one code card with SQL highlight | `getProblem` |
| Suggestions | status pipeline (bar and counts, is the status filter), Problem column with type swatch, Speedup bar from 0 to 5× with a mark at 1× | `listSuggestions` |
| Verifications | count per verdict; columns Suggestion, Verdict, Requested | `listVerifications` |
| Tablet | place in code moves under the title; Suggestions hides the Problem column | none |
| Phone | small tiles, list rows "type + title, share bar"; Suggestions and Verifications as cards | none |

Shared parts: `StatTile`, `SegmentBar`, `Meter` and `toneColor` in `shared/ui`; chart colours as tokens
(`--color-chart-*`, `--glow-*`). Colour is never the only cue: every bar has its number or an accessible label (D6).

Kept on purpose: the Period filter, the three offered questions under "Explain with AI assistant", icons in chips (D6),
"Verify again" on a tested suggestion (quiet button under the speedup).

Next change (needs the API): hourly queries chart and per-row sparkline (`ProblemSummary`), before and after
medians with a speedup column and "Why it failed" (`VerificationSummary`, `SuggestionSummary`).

## Consequences
- More signal per screen without more text; the pages make no new requests (the menu reuses the page queries).
- Visual snapshots of the adaptive suite (nightly, Docker) need renewal.
- Live status in the menu comes from ADR 0060, not from this change.
