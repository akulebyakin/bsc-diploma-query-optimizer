# ADR 0107: One path from a problem to its fix

- Status: accepted (owner decided, project thread 2026-12-28)
- Date: 2026-12-28

## Context
In two usability sessions the testers did not know what to press next: a fix could be tested, accepted, added to the
plan, marked as changed and checked live, on five pages. Pressing "Code is changed" too early had no way back, and a
fixed problem did not say what had fixed it.

## Decision
A problem has fixes, a fix has tests, and the plan holds the chosen fixes. Each page offers one next step.

| Part | Choice |
|---|---|
| Decision | "Add to plan" is the decision; step "Accept" is gone. A fix goes into the code when its test showed an improvement, or when it cannot be tested |
| Reject | the "Won't fix" mark of the problem (ADR 0099), next to "Add to plan"; it takes the problem's unfixed fixes out of the plan, and a marked problem cannot be planned |
| Undo | "code changed" can be taken back, also for a fix that works live |
| Fixed | the first time a fix works live, its numbers, time, and pull request or person are kept (V52) |
| Live check | shows how many requests came and how many are needed; new code runs from the first restart after the change (since ADR 0114: the latest one); an index that is removed and an application that reports no start need none |
| Links | the team may enter the address of the application (V52), so the check links to the page to open |
| Lists | the period filters open problems only: fixed and rejected ones are a history |

The operation `decide` stays for agents and old data; an accepted suggestion still counts as ready.

## Alternatives
| Alternative | Why not |
|---|---|
| Keep Accept for tech leads | a second yes to the same question; the pull request already has a review |
| Reject a single fix | two kinds of "no" on one page; an unwanted fix is just not added |
| Compute "fixed" on each read | the requests are deleted after 30 days, and the result would change with the traffic |

## Consequences
- Amends ADR 0091 (steps of the plan) and ADR 0099 (the mark and the plan).
- A developer can bring a tested fix into the plan without a tech lead; the review of the pull request is the control.
- A fixed problem found again later is open again, but its first result stays in the tab "Fixed".
