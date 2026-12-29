# ADR 0111: Problems by endpoint, two ways to change the code, explained live check

- Status: accepted (usability sessions P3 and P4 of 2026-12-29 and the owner's requests in them); changes ADR 0110
- Date: 2026-12-29

## Context
Two participants went through the new path (ADR 0107, ADR 0110) on the PetClinic demo:

| Seen | Why it confused |
|---|---|
| A long list where rows of one endpoint stood apart | no picture of one slow page |
| "100%" in "Share of time" | percent of what |
| "Change it by hand", "Changed by hand" | says who, not what; an agent had made the change |
| "No effect yet" on an index made by hand | the check counted queries, an index only makes them faster |
| "1 → 0 queries per request" | the query was gone, which the numbers do not say |
| Three tabs for changing the code | the two real choices were not next to each other |
| "Can't be tested on a copy" | no reason |
| Search did not find an endpoint; one endpoint per filter | the endpoint is what a tester knows |
| "Register a project" in the tour | it only went to the next step |
| Live page | no time of a request, so one's own request could not be found |

## Decision
| Part | Choice |
|---|---|
| Problems | endpoints with several problems are a heading with their problems under it; it folds. "Too many queries per request" stays that heading where there is one. Endpoints are ordered by their first problem |
| Share of SQL time | new name, explanation behind "i"; new column "Runs" |
| Search and filter | search covers the endpoint; several endpoints can be chosen (`endpoint` repeats in the address) |
| Name of a fix | without a suggestion it says what to do: "Add pagination: visits". The API sends it (`fixTitle`, `PlannedFix.title`) |
| Change the code | two buttons, "Create pull request in GitHub" and "Copy prompt for AI agent"; a change by hand is under "Show the change" |
| Live check | a fix for one slow query works when its queries drop by 10% or its average time by 20% over 5 runs; the API says which (`liveMeasure`) |
| "No effect yet" | says what it means and offers "Check again" |
| Query that is gone | "Old query no longer runs" instead of numbers |
| Test | "Test result:" before the verdict, "Test again" when it is not clear, the reason when a test is impossible |
| Live | "Last request" per endpoint, the 10 latest requests with their time, the time of the typical and slowest one |
| Tour | a link to a page ends the tour there; a step for connecting an AI agent over MCP |

## Alternatives
| Alternative | Why not |
|---|---|
| Heading for an endpoint with one problem | doubles the list |
| Group in the API | agents and reports need the plain findings, as in ADR 0110 |
| Send the requests of the live check from the platform | it knows neither addresses nor parameters of the application, and forms change data |

## Consequences
- The average time after the change includes the first cold runs, so a small gain can show late.
- The screenshots in the tester guide show the version that the demo pins, before this ADR.
