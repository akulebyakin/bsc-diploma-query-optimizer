# ADR 0109: Settings and account on one page each

- Status: accepted (owner decided, project thread 2026-12-28)
- Date: 2026-12-28

## Context
The project settings were four pages behind tabs, and none of them said what was still missing. Profile and display
settings were two more pages. The owner asked for fewer pages, less text, and one thing to press next (ADR 0107).

## Decision
| Part | Choice |
|---|---|
| Project settings | one page with four rows: Application, Database copy, GitHub, Members. A row shows its state and opens in place |
| Next step | the first row that is not set up has the only bright button; an opened row brings its own |
| Addresses | each row keeps its old address (`settings/connection` and so on), so links and the return from GitHub still work |
| Account | name, sign-in, display and agent keys on `/profile`; `/settings/display` leads there |
| Projects | a column "Next" replaces last data, queries in 24 hours and the registration date |
| Live | the slowest endpoint is the next step; the tiles "Slowest" and "Fastest" and the links to suggestions are gone |
| Versions | two groups: "Look at these first" and "Nothing to do" |

## Alternatives
| Alternative | Why not |
|---|---|
| Keep the tabs and add states to them | the content still jumps between pages, and tabs do not wrap well on a phone |
| Rows without addresses | the link "Add a database copy" and GitHub's return address could not open their row |

## Consequences
- The Figma frames of SCR-02, SCR-04, SCR-12, SCR-15 to SCR-18, SCR-20 and SCR-21 show the earlier design.
