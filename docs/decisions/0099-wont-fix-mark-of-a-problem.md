# ADR 0099: "Won't fix" mark of a problem

- Status: accepted (owner approved, project thread 2026-12-27)
- Date: 2026-12-28

## Context
A team sometimes knows a problem and leaves it: an admin page, a table of ten rows. Until now it stayed open for
ever, was counted, and hid the problems that still need work.

## Decision
A tech lead can mark one problem as "Won't fix" and take the mark back.

| Part | Choice |
|---|---|
| Storage | third status `WONT_FIX` of `problem`, with reason, time and author (V47); each mark and its removal is in `audit_log` |
| Reason | required, 10 to 500 characters, as for a rejected suggestion |
| Who | tech lead, the role that already accepts and rejects fixes; everybody sees the mark and the reason |
| Scope | this problem only: one query at one place, not its type and not the other findings of the query |
| Counts | not open: left out of the menu, the project list, the overview, Live and the agent report |
| List | own tab "Won't fix"; grey in "All" |
| Later analyses | keep the mark, also when the problem is found again |
| Taken back | open if the latest analysis found it, otherwise "No longer found"; the reason is removed |
| Suggestions and fix plan | unchanged; a marked problem has no "Add to plan" |

## Alternatives
| Alternative | Why not |
|---|---|
| Flag beside the status | every count of open problems would need a second condition |
| Hide a type for the whole project | the reason holds for one place, and new findings of the type would be missed |
| Comment in the code of the application | needs a change and a release for a note about priorities |
| Mark ends after some weeks | the problem comes back without news; the tab lists all marks for a review |

## Consequences
- A marked problem that gets worse stays silent. Its calls and share of time are still updated.
