# User flows and navigation

The flows are the scenarios of the UX specification (section 4); this page maps each step to the route of the
application and the test that runs it.

![Navigation of qopt-web](diagrams/navigation.png)

*Figure 1. Routes and transitions; dashed lines are guard redirects. Source: [`diagrams/navigation.mmd`](diagrams/navigation.mmd).
The full sitemap with roles is Figure 3.1 of the UX specification ([`docs/ux/diagrams/sitemap.png`](../ux/diagrams/sitemap.png)).*

## SC1. Connect an application and see the first collected queries
Flow diagram: [`docs/ux/diagrams/sc1-connect-project.png`](../ux/diagrams/sc1-connect-project.png). Actor: Administrator.
End-to-end test: `qopt-web/e2e/sc1-connect-application.spec.ts`.

| Step | Route or element | What the application does |
|---|---|---|
| SC1.1 | `/sign-in` | Form sign-in; returns to the address asked for or to Problems |
| SC1.2 | Project switcher > All projects -> `/projects` | Projects table; own projects and those the user is a member of; "Register project" |
| SC1.3 | Dialog "Register project" | V-04, V-05 (live counter, typing not blocked), ERR-03 under the field; button spinner prevents double submit |
| SC1.4 | Dialog state "Project registered" | Key shown once, "Copy" -> S-01 and "Copied" for 2 s, ERR-04 if the clipboard is blocked; closing without copying asks C-01 |
| SC1.5-SC1.6 | `/projects/:id/settings/connection` | Steps 1-3 with Maven snippet for Boot 3 or 4, masked key; "Waiting for the first queries... 0:42", checked every 5 s; checklist I-04 after 60 s |
| SC1.7 | Same page, then `/projects/:id/problems` | S-03 "First queries received..." and "Open problems" |

## SC2. Investigate a slow endpoint and verify a suggestion
Flow diagram: [`docs/ux/diagrams/sc2-verify-suggestion.png`](../ux/diagrams/sc2-verify-suggestion.png). Actor: Developer.
End-to-end tests: `qopt-web/e2e/sc2-problem-to-result.spec.ts`.

| Step | Route or element | What the application does |
|---|---|---|
| SC2.1 | `/projects/:id/problems?endpoint=GET+%2Fowners` | Filters and search in the address; sorted by share of time; E-03, E-04, E-05, ERR-11 |
| SC2.2 | `/projects/:id/problems/:problemId` | Detail pane from 1280 px, full page below or with "Open full page"; repeat strip with text alternative, query, place in code, suggestions |
| SC2.3 | `/projects/:id/suggestions/:sid/verify` | Diff of the change, workload, database copy, runs 10-50 (V-07..V-09); ERR-05 without a copy (DBA sees "Add database copy") |
| SC2.4 | `/projects/:id/verifications/:vid` while queued or running | Steps 1-4 with "In progress", progress bar, time left, "Cancel verification" (C-03); polled every 5 s; ERR-10, ERR-12, I-07 |
| SC2.5 | Same address when finished | Switches to the result in place and announces "Verification finished. Verdict: ..." |

## SC3. Tech lead decides on a tested suggestion
Flow diagram: [`docs/ux/diagrams/sc3-decide.png`](../ux/diagrams/sc3-decide.png). Actor: Tech lead.
Tests: `e2e/sc2-problem-to-result.spec.ts` (accept), `src/features/decide-suggestion/ui/DecisionPanel.test.tsx`
(I-08, V-10, ERR-09, role).

| Step | Route or element | What the application does |
|---|---|---|
| SC3.1 | `/projects/:id/suggestions?status=VERIFIED` | The decision queue: tested suggestions with verdict and speedup |
| SC3.2 | `/projects/:id/verifications/:vid` | Verdict and speedup first, then the decision and the evidence |
| SC3.3 | Tabs "Numbers", "What changed", "Conditions", "History" (sections on a phone) | Change in place, `?show=` in the URL |
| SC3.4 | Decision panel | Accept (note up to 500, S-04), Reject (reason 10-500, V-10, V-11, S-05), Reopen (C-04); no Accept unless "Improves" (I-08 behind the "i"); ERR-09 if someone else decided |

## Error and alternative paths covered by tests
| Path | Test |
|---|---|
| ERR-01 wrong password, e-mail kept | `e2e/errors.spec.ts` |
| 401 guest -> sign in -> back to the page | `e2e/errors.spec.ts`, `src/app/router/guards.test.tsx` |
| 403 Administration for a developer | `e2e/errors.spec.ts`, `guards.test.tsx` |
| 404 unknown problem and unknown address | `e2e/errors.spec.ts` |
| ERR-11 server error on the list, "Try again" | `e2e/errors.spec.ts` |
| V-08 runs out of range | `e2e/sc2-problem-to-result.spec.ts`, `start-verification/model/schema.test.ts` |
| Keyboard: Enter, arrows, Esc back to the row | `e2e/accessibility.spec.ts` |
