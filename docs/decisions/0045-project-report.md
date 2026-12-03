# ADR 0045: Project report for a period, built in the SPA

- Status: accepted (coding role, front-end review recommendation 3, owner's decision of 2026-12-03 "a simple form";
  the owner reviews it with the pull request)
- Date: 2026-12-03

## Context
The front-end review asks for a report per project and period with the problems, the suggestions and the results of
the verifications. The result page of one verification already serves as a report of that verification. The owner
asked for a simple form. The report is not part of the research claim (verification by replay), so it must not need
new storage or a new API version.

What the API already has: `listProblems` filtered by period (24 hours, 7 or 30 days), `listSuggestions` with status,
verdict, speedup and last test time, `listVerifications` with status, verdict and request time.

## Options
| Criterion | A. Report page in the SPA from the existing list operations, CSV download and print | B. New API operation that returns the report (JSON, CSV or PDF) | C. PDF generated on the server |
|---|---|---|---|
| Contract change | None | New operation, contract version | New operation and a PDF library |
| Same numbers as the screens | Yes: same operations | Must be kept in step | Must be kept in step |
| Shareable file | CSV; PDF through the browser's print | Yes | Yes |
| Effort | Small | Medium | Large |
| Size limit | First page of each list (200 items, as the screens) | None | None |

## Decision
Option A.
- Page "Project report" (`/projects/{id}/report`), opened from the Verifications page; the period is the problems
  period (24 hours, 7 days, 30 days).
- Contents: problems detected in the period (from `listProblems` with that period); suggestions for those problems or
  tested in the period; verifications requested in the period; counts by type, status and verdict at the top.
- "Download CSV" gives one file with a `section` column (problem, suggestion, verification). "Print" uses the
  browser's print dialog, which can save as PDF; the print style hides the navigation and the buttons.
- The report is assembled by a pure function so that it is unit-tested apart from the page.

## Consequences
- No new API, storage or version; the report shows what the screens show.
- A project with more than 200 problems, suggestions or verifications in a list is cut at 200, like the screens; the
  page says so when a list is full.
- Periods are those of the problem analysis; a custom date range would need an API change and is not offered.
