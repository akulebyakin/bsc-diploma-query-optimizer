# ADR 0081: A problem opens as a wide panel beside a short list

- Status: accepted (owner's choice of two mockups, project thread 2026-12-25)
- Date: 2026-12-25
- Replaces the 368 px detail pane (D19) and the assistant's entry in the problem of ADR 0051

## Context
The owner could not read the problem details: the pane was narrow, and "446 calls", "100% of time", "44 statements per
request" and "48 max" do not say what is wrong. For a chatty request the share of time is always 100%, and its repeated
queries were plain text without a link to their own fixes.

## Options
| Criterion | A. Short list and wide panel | B. Separate page |
|---|---|---|
| Next problem | in the list beside it | arrows or back |
| Room | most of the window | all of it |
| Fix of a chatty request | on the line of its query | in a third column |

## Decision
Option A.

| Part | Choice |
|---|---|
| Headline | what happens, in words: "One request runs 44 database queries" |
| How bad is it | one picture per problem type; the usual value first, the maximum as a mark |
| Fixes | on the line of their query, "Open fix" (tested) or "Test fix" |
| Raw data | SQL and totals in a closed "SQL and raw numbers" |
| Assistant | "Ask AI" (ADR 0083); open, it takes the place of the list, on a phone of the content |
| API | `ProblemDetail.topQueries` links each repeated query to its problem and best suggestion; `measure` is the one number of a problem |
| Titles | "Same query repeated: visits", "Search without an index: owners" |

![Many queries in one request](../ux/mockups/problem-card/desktop-many-queries.png)

## Consequences
- The same words on every page: *query* (not call or statement), *request*, *N times* for repeats, *×* for a speedup.
- Filters are one click away while a problem is open.
- `measure` and `topQueries` are computed when read, so there is no migration.
- Figma frames of SCR-05 and SCR-06 show the design before this decision.
