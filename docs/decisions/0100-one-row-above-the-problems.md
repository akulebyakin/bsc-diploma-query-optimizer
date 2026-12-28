# ADR 0100: One row above the problems

- Status: accepted (owner approved the mockup, project thread 2026-12-28)
- Date: 2026-12-28
- Changes the header of ADR 0061 and the "Filters" button of ADR 0081

## Context
Title, status tabs and filters took three rows before the data, and "Filters" stood in the far right corner.

## Decision
| Part | Choice |
|---|---|
| Header | title, status tabs, search, "Filters" and "Explain the top problem" in one row, with and without an open problem |
| "Filters" | beside the search; opens Endpoint, Type and Period over the page, so the data does not move |
| Filter that is set | chip with "x" beside the button, and a number on the button |
| Left out | project name and Live badge: the project switcher shows both |
| Under 75 rem | "Explain the top problem" shows only its star |
| Under 64 rem | title in a row of its own; under 46.5 rem also the status tabs |
| "Problem queries" chart | the mouse shows hour or day and value; a click opens Live for the same period (30 days: all time) |

![One row above an open problem](../ux/mockups/problems-header/open-problem.png)

## Alternatives
| Alternative | Why not |
|---|---|
| Filters always visible | needs a second row at 1280 px |
| Chart opens Live at the chosen hour | Live has periods that end now, no past hour |
| Chart filters the list by hour | a problem is a finding over the whole period, not of one hour |

## Consequences
- Changing Endpoint, Type or Period takes one more click.
- Without room for the chips only the number on the button says that filters are set.
- Figma frames of SCR-05 show the design before this decision.
