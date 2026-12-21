# ADR 0057: First-visit tour of the web interface

- Status: accepted
- Date: 2026-12-21

## Context
The owner asked for a tutorial that runs the first time a user opens the site: where each section is and how to
connect a project. New users (experts in the review, usability participants) landed on Problems with no explanation
of the five sections, and the connection steps (SCR-04) are two clicks away under Project settings, a name that does
not say "connect". The interface itself is approved (D19, D20, D23) and must keep its look.

## Options
| Criterion | Coach-mark tour over the real interface | Welcome page or dialog with text and pictures | Third-party tour library (Shepherd, driver.js, react-joyride) |
|---|---|---|---|
| Shows where things are | yes, highlights the real element on every device class | describes it in words | yes |
| Effort | about a day, own code | hours | hours, but styling, focus and dark mode to adapt |
| Dependencies | none | none | one more runtime package and its updates |
| Accessibility control | full: native modal `<dialog>`, focus on the step title | full | depends on the library |

## Decision
An own coach-mark tour (`qopt-web/src/features/product-tour`), mounted once in the signed-in layout:
- It opens by itself 0.4 s after the first signed-in page, once per user and browser (`localStorage`
  `qopt.tour.seen`, a list of user ids). "Skip tour", Esc and "Finish" mark it seen; the link of the connection step
  opens SCR-04 and the tour goes on over it with the remaining steps. The account menu has "Take the tour" to open it again. Not opened by itself on a watch (I-11).
- Steps: welcome; project switcher; Problems; Suggestions; Verifications; "Connect your project" on Project settings
  with the three connection steps and a link to SCR-04 (to the project list for an administrator without projects);
  Administration for an administrator; the account menu. 7 steps, 8 for an administrator.
- Each step highlights the element marked `data-tour` that is visible on the current navigation pattern (sidebar,
  rail, top bar or bottom tab bar, ADR 0014); the card goes to its right, below, above or left, or in the middle.
- The tour is a modal `<dialog>` over the whole screen: the page is inert, focus moves to the step title on every
  step (6.5), Arrow keys go forward and back. It uses the existing tokens, so Light, Dark and reduce motion apply.
- Tests: the demo users start as having seen the tour in Vitest (`src/test/setup.ts`) and Playwright
  (`storageState` in `playwright.config.ts`); `e2e/product-tour.spec.ts` starts from empty storage and checks the
  flow and axe WCAG 2.2 AA in both themes. The system test skips the tour after sign-in.

## Consequences
- No API, database or backend change; the state is per browser, so a user sees the tour again on a new browser or
  after clearing site data. A server-side flag would need a new field on the current user.
- The step texts are in the SPA, not in the message catalogue (5.11); a section renamed in `nav-items.ts` needs its
  step text checked too.
- New navigation elements that the tour should point at need a `data-tour` attribute.
