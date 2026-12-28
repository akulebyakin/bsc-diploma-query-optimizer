# ADR 0110: Problem groups, a page for fixed problems, fixes without a test

- Status: accepted (owner's feedback on the live site, project thread 2026-12-28); changes ADR 0107 and ADR 0091
- Date: 2026-12-28

## Context
The owner walked the new path (ADR 0107) on the live site:

| Seen | Why it confused |
|---|---|
| "Too many queries per request" lists problems inside a problem | they looked like rows of equal rank and were counted twice |
| All problem types have one colour | nothing to tell them apart in a list |
| One of two planned fixes cannot be selected | it has no test and the project has no database copy |
| "2 fixes work live" next to "Fixed 1" | the list asked the API for open problems only, its default |
| "Something went wrong on our side" | the site was being updated |
| "Your turn"; a button at the far edge of a band | whose turn; which text the button belongs to |

## Decision
| Part | Choice |
|---|---|
| Group | an open "Too many queries per request" is the heading of the open N+1, repeated query, row-by-row write and id per row problems of its endpoint. The group is not counted; the site groups, the API stays as it is |
| Card of a group | "To fix this, fix 2 problems": share of the queries, state, "Add to plan" or "Choose a fix"; a problem links back to its group |
| Colours | one per family: repeated queries violet, writes row by row amber, rows and indexes blue, connections pink; always with icon and name. Green and red stay for results and decisions |
| Fix without a test | may go into the code. Its state is "Not tested" with "Test first" beside it, or "Can't be tested"; the pull request and the text for Claude Code say so. It is never called recommended, verified or proven |
| Fix whose test showed no gain | not selected by itself |
| Fix plan | one list by request instead of the cards "Test" and "Change the code" |
| Steps | Choose a fix, Test (advised), Change the code, Check live |
| Fixed | a page of its own in the menu, one row per fix that works live or problem that is gone; the count in the menu is the number of rows |
| Update of the site | an answer that is not JSON with 404, 502, 503 or 504 comes from the web server: I-26, and the page loads by itself when the API is back |
| Buttons | next to the text they belong to |

## Alternatives
| Alternative | Why not |
|---|---|
| Keep the test as a condition | a project without a database copy could not use half of its fixes |
| Group in the API | agents and reports need the plain findings; the rule is small |
| Keep the tab "Fixed" as well | two ways to one list |

## Consequences
- US3.4 stays: an assistant's proposal becomes a recommendation only through verification.
- On a phone an administrator has no tab for Fixed; the Fix plan links to it.
- The Figma frames of SCR-05, SCR-06 and SCR-19 show the design before ADR 0107.
