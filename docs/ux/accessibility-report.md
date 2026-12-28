# Accessibility report (issue #63, NFR7)

Checks against the UX specification section 12 (WCAG 2.2 AA).

| Section | What | Evidence for `qopt-web`? |
|---|---|---|
| 1, 1.1 | current checks of the React SPA (`npm run verify`, CI) | yes |
| 2-4, 6-8 | first pass, 23-24 Nov 2026, on the server-rendered pages retired by ADR 0011 (test removed, ADR 0015) | no, record of faults found then |
| 5 | design review in Figma page 07 | design |

## 1. Current checks in `qopt-web`

| Item | Value |
|---|---|
| Date | 25 Nov 2026 |
| Browser | Chromium of Playwright 1.65.1, headless; device emulation of `qopt-web/playwright.config.ts` (11 devices, ADR 0014) |
| Checker | axe-core 4.14.1 through `@axe-core/playwright` 4.14.0 (MPL-2.0, test scope), tags `wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa`, `wcag22aa` |
| Data | the mock API with the PetClinic demo data (`docs/api/openapi.yaml`) |
| Modes | Light and Dark (`prefers-color-scheme`) |

| Test | What it checks |
|---|---|
| `e2e/accessibility.spec.ts` | axe on sign-in, Problems with the detail pane, test result, Connection and rejected problems in Light and Dark (10 runs); keyboard flow on Problems (Enter opens a problem, arrows step, Escape closes and focus returns to the row); motion stops with reduced motion; phone layout with the bottom tab bar and no sideways scroll |
| `e2e/adaptive/accessibility.spec.ts` | axe on the 7 key screens (SCR-04, SCR-05, SCR-06, SCR-07, SCR-09 with and without the reject dialog, SCR-16) on the Mobile, Tablet and Desktop variants in Light and Dark (42 runs) |
| `e2e/adaptive/layout.spec.ts` | on 11 emulated devices: nothing overflows sideways, overlaps or is clipped; touch targets at least 44 x 44 CSS px on touch screens (the five-icon row of the watch: 44 px high, at least 36 px wide, `docs/adaptive-ui/README.md`) |
| `e2e/accessibility-behaviour.spec.ts` (21 Dec 2026) | focus order by region on Problems and Verification result; focus in, inside and after the decision dialogs; what the status region says during a verification; when the character counter is announced (section 1.1) |
| `e2e/adaptive/zoom.spec.ts` | 200 % and 400 % zoom (WCAG 1.4.4 and 1.4.10): no content or function is lost and the page does not scroll sideways |
| Component tests (Vitest, Testing Library) | accessible names, roles, `aria-sort`, dialogs, live regions and error texts of each component and page |

**Result (25 Nov 2026):** no axe violation in any of the 52 runs; the layout, target and zoom checks pass on every
device. Not covered by these checks: a screen reader, Windows high contrast mode and the non-text contrast of the
rendered charts (section 7 lists what is needed).

### 1.1 Behaviour in the running application (21 Dec 2026)

Recommendation 2 of the expert UX review: the checks that axe cannot make, run on the demo build (mock API,
PetClinic data) in Chromium 1440 x 900, keyboard only, tech lead account. Each one is now a test in
`e2e/accessibility-behaviour.spec.ts`.

| Check (row of spec section 12) | What was done | Result |
|---|---|---|
| Focus order on SCR-05 Problems (8) | Tab from the top of the page | pass: skip link, sidebar (brand, project switcher, 4 sections, account), page header, hint, filters, sort buttons, rows. Enter on a row moves focus to the pane title, Tab walks the pane (assistant, copy buttons, suggestions), Esc returns focus to the row |
| Focus order on SCR-09 Verification result (8) | Tab from the top of the page | pass (22 Dec 2026, ADR 0069): skip link, sidebar, breadcrumb, Copy the fix, "i", Add to plan, Reject (28 Dec 2026, ADR 0107), the evidence tabs (arrow keys move between them) |
| Decision dialogs on SCR-09 until ADR 0107, now one Reject dialog (6, 7) | Accept, Reject and Reopen opened with Enter; Tab 4 times; Esc; Reject and Reopen sent | open: focus on the note or reason field (on Cancel in C-04); Tab stays in the dialog (the page behind is inert); Esc returns focus to the button that opened it. **Failed, fixed:** after Reject, Accept or Reopen was sent the button that opened the dialog was replaced, and focus fell to the page body. Focus now moves to the "Decision" heading of the panel, and the next Tab reaches "Reopen decision" |
| Character counter of the note and reason fields (17) | typed a reason into the Reject dialog | **Failed, fixed:** the counter "N / 500" was a live region, so a screen reader would read it after every key. The visible counter is now read with the field (`aria-describedby`); a separate polite message is said only at the limit or past it |
| Progress of a verification on SCR-08 (17) | started a verification of 10 runs and recorded every text of the status regions until the result | pass with a fix: "Waiting for a free worker", "Step 1 of 4" to "Step 3 of 4", then "Verification finished. Verdict: Improves."; focus stays on the page title, the result replaces the progress in place. **Fixed:** the region of SCR-08 was created together with its first text, which screen readers often skip; all these messages now go through one status region of the app (`Announcer`) that exists for the whole visit |
| Filter result count on SCR-05 (17, 20) | Type filter changed with the keyboard | **Missing, added:** focus stays on the filter, but the new number of rows was not announced; now the app's status region says "N problems shown." |
| Result change on SCR-09 (17) | Reject and Reopen sent | pass: the toast region (polite) says "Suggestion rejected. The reason is saved in the history." |
| Reflow at 400 % zoom (320 x 200 CSS px) and 200 % (5) | `e2e/adaptive/zoom.spec.ts` on SCR-05, SCR-06, SCR-07, SCR-09, SCR-04, SCR-16 | pass: no sideways scroll, nothing overlaps or is cut off, every section and the main action stay reachable (12 runs). Phone widths from 320 px: `layout.spec.ts` |

Still open from this list: what a screen reader actually says (section 7). The tests check the text of the regions,
not speech.

## 2. Earlier pass on the retired server-rendered pages: method

| Item | Value |
|---|---|
| Date | 23 Nov 2026 |
| Build | branch `feat/ui-accessibility` (issue #63) on top of the merged UI issues #59-#62 |
| Browser | Chromium 156.0.8078.4, headless, through Playwright for Java 1.64.0 (Apache-2.0, test scope) |
| Checker | IBM Equal Access accessibility checker engine 4.0.34 (`accessibility-checker-engine`, Apache-2.0), rule set `WCAG_2_2` (WCAG 2.2 A and AA), vendored in `qopt-platform/src/test/resources/a11y/ibm-equal-access/` |
| Test | `AccessibilityTest` (Java), part of `./mvnw test` at the time; removed on 25 Nov 2026 with the retired pages' check |
| Data | values of the demo seed (`docs/database/sql/20_test_data.sql`): project petclinic-demo, its three problems, the batch-fetching suggestion with the verdict Improves |
| Screen states | SCR-01 empty and with ERR-01; SCR-05 list and with the detail pane; SCR-07 form and with V-08; SCR-09 result as tech lead (runs and conditions open) and with the reject dialog showing V-10 |
| Modes | Light and Dark (`prefers-color-scheme`) for the automated check; Light for the other checks |
| Screen reader | not used in this pass (see section 7) |

| Method note | |
|---|---|
| Serving | MockMvc answered every request, so real templates, CSS and JS ran without a database |
| Motion | each check waited for entrance transitions to end (resting state) |
| Negative control | `engineFindsKnownFaults`: missing alt text, unlabelled field, low contrast all reported; each check also asserts > 50 rule results |

## 3. Automated check (row 25, NFR7)

**Result: 0 violations on all 8 screen states in both modes (16 runs).**

Two real violations found on the first run, both fixed:

| Rule | Screen | Cause | Fix |
|---|---|---|---|
| `input_autocomplete_valid` | SCR-01 | `type="email"` together with `autocomplete="username"` | field is `type="text" inputmode="email" autocomplete="username"`; the e-mail check (V-02) also applies to `inputmode="email"` |
| `aria_form_label_unique` | SCR-07 (every page with a form) | the sign-out form in the sidebar and the page form had no distinct names | every form has its own `aria-label` (Sign out, Verify suggestion, Filters, Register project, ...) |

"Potential violations" (need a person) reviewed:

| Rule | Count (16 runs) | Where | Decision |
|---|---|---|---|
| `style_focus_visible` | 90 | every focusable element | covered by `focusIsVisibleOnEveryTabStop` (row 7): every Tab stop shows an outline or ring |
| `input_label_visible` | 52 | icon buttons (Sign out, Copy, - and +, Close details), selects of SCR-07 | icon buttons have an accessible name and a tooltip, as specified in 6.5; the selects have visible `<label for>` labels |
| `element_tabbable_unobscured` | 36 | sidebar links | covered by the same test: at every Tab stop the element is not covered (checked at its centre) |
| `style_color_misuse` | 16 | chips, verdict and status | colour always comes with an icon and a word (6.1); chart series also differ by shape (circle, square) |
| `element_tabbable_visible` | 12 | skip link | hidden until focused by design; `structureOfEveryScreen` checks that it is the first Tab stop |
| `text_sensory_misuse` | 4 | "What does this mean?" on SCR-09 | **fixed**: "below the band / above it" replaced by the numbers 0.95 and 1.05 |
| `text_block_heading` | 4 | brand "Query Optimizer" on SCR-01 | the brand is a name, not a heading; the page has its `h1` "Sign in" |
| `form_submit_button_exists` | 4 | filter form of SCR-05 | filters apply on change (5.5); without JavaScript a submit button appears (`<noscript>`) |
| `style_highcontrast_visible` (manual) | 16 | all pages | Windows high contrast mode was not tested (no Windows machine in this pass) |

## 4. Other automated checks (parts of the manual pass)

| Test | What it checks | Result | Fixes made |
|---|---|---|---|
| `structureOfEveryScreen` | `lang="en"`; one `h1`; no skipped heading level; title ends with "Query Optimizer"; one `main`; navigation landmark and skip link as first Tab stop on shell pages | pass | - |
| `contentReflowsAt320And640Pixels` | no horizontal page scroll at 320 CSS px (400% zoom of 1280) and 640 CSS px (200%) | pass | - |
| `textSpacingCanBeIncreased` | line height 1.5, letter spacing 0.12 em, word spacing 0.16 em, paragraph spacing 2 em: nothing overflows the page | pass | - |
| `focusIsVisibleOnEveryTabStop` | 60 Tab presses on SCR-01, SCR-05 with pane, SCR-07, SCR-09: focus indicator visible and element not covered | pass | - |
| `targetsAreAtLeast24Pixels` | buttons, inputs, selects, summaries, tabs at least 24 x 24 px | pass after fixes | password "Show" toggle was 34 x 20 px; the `summary` of the details sections was 20 px high: both now at least 24 px |
| `keyboardOnlyUse` | SCR-01 Tab order email, password, Show, Sign in, with `autocomplete` username and current-password; SCR-05 filter change keeps focus on the filter; Enter on a problem opens the pane, Escape closes it and focus returns to the row; SCR-09 reject dialog opens with Enter, focus never reaches the page behind it, Escape closes it and focus returns to the "Reject" button | pass after fix | pressing Escape within about 20 ms of the pane opening followed the close link as a plain link (full page load, focus lost); the close link was then bound by the page script first, and focus was restored after any partial update that removed the focused element |
| `motionIsShortAndStopsWithReduceMotion` (24 Nov 2026, replaces `reducedMotionStopsAnimation`) | on SCR-09 while the result loads and the reject dialog opens: the motion tokens are 120, 180 and 200 ms, no animation is longer than 200 ms, no chart or number is animated, buttons and the dialog use the tokens; with "reduce motion" every token is 0 ms, every running transition is at most 0.01 ms and the spinner stops | pass | - |
| `relationshipsAndTextAlternatives` | every `aria-describedby` target exists; toast region and connection banner present; request strip has `role="img"` with the text of 5.6; both SCR-09 charts have `role="img"` with a description; runs table has 20 rows | pass | - |

Earlier recorded checks used below: `ProblemsPageTest`, `VerificationPagesTest`, `AdminPagesTest`, `WebInterfaceTest`
(texts, errors, roles, `aria-sort`, dialogs re-opened with the input kept) and the keyboard walk-through of SCR-05
in `docs/ux/ui/scr-05-keyboard-walkthrough.txt` (issue #60).

## 5. Design review in Figma (page 07)

Page 07 holds one board per screen (SCR-01, SCR-05 with pane, SCR-07, SCR-09 tech lead): numbered focus stops,
landmarks, heading levels, text alternatives and a notes panel. Images: `docs/ux/figma/accessibility/`.

| Item | Result |
|---|---|
| Text contrast | 9 frames (Light + Dark), every text layer vs nearest background: lowest 5.30:1 Light, 5.89:1 Dark; no token changed |
| Muted text on selected background | pair would be 4.47:1 Light; none of 81 muted layers sits on it (selected row uses `color.text.secondary`, 6.65:1); build maps muted → secondary in `.is-selected`, `[aria-current="page"]` |
| Boards (24 Nov) | tech lead boards drop the Administration stop; whole section 12 checklist added as a board |
| Fixed in the build | sidebar landmark renamed "Main" → "Sidebar" |
| SCR-09 board (22 Dec 2026) | redrawn for ADR 0069 with the focus order, landmarks and headings of the build; 44 text layers, lowest 5.71:1 Light, 7.95:1 Dark |
| Frame vs build | build has focusable breadcrumbs on SCR-07; SCR-07 frame shows a Copy button the build lacks |

## 6. Result per checklist row in the earlier pass (section 12)

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | Text contrast | pass | engine rule `text_contrast_sufficient`, both modes, 0 violations; palettes in `docs/ux/tools/contrast.py` |
| 2 | Non-text contrast (control borders, focus ring, chart marks) | not checked in the build | the engine does not measure non-text contrast; token pairs pass in `contrast.py` (design), rendered charts not measured |
| 3 | Not by colour alone | pass | chips and verdicts with icon and word (tests of #61 check the icons); chart series differ by shape and legend; potential findings reviewed above |
| 4 | Readable fonts, text spacing | pass | `textSpacingCanBeIncreased`; type tokens 12 px and larger (6.3) |
| 5 | Reflow at 320 CSS px | pass | `contentReflowsAt320And640Pixels` |
| 6 | Keyboard, no trap, dialogs and Esc | pass on the four screens | `keyboardOnlyUse`; arrow keys in tabs (SCR-04) not in scope of this pass |
| 7 | Visible and unobscured focus | pass | `focusIsVisibleOnEveryTabStop` |
| 8 | Logical focus order | partly checked | order annotated for all four screens on Figma page 07; in the build SCR-01 order checked and SCR-05 order recorded in the walk-through of #60; SCR-07 and SCR-09 order not recorded in the build |
| 9 | Skip link and landmarks | pass | `structureOfEveryScreen` |
| 10 | One `h1`, headings in order, page titles | pass | `structureOfEveryScreen`; title texts in `WebInterfaceTest`, `ProblemsPageTest` |
| 11 | Target size | pass after fixes | `targetsAreAtLeast24Pixels` |
| 12 | Visible labels, hints and errors linked | pass | engine label rules; `relationshipsAndTextAlternatives` (`aria-describedby`) |
| 13 | Errors in text with a correction | pass | messages of 5.11 rendered and asserted in the page tests (V-01 to V-16, ERR-01, ERR-03, ERR-06 ...) |
| 14 | Confirmation for important actions | partly | C-01, C-02, C-04, C-05 built and tested; C-03 (cancel a verification) not built, open decision O1 |
| 15 | Input not asked twice, kept after errors | pass | page tests: e-mail kept after ERR-01, project name, user form and reject reason kept after errors |
| 16 | Password managers and paste | pass | `keyboardOnlyUse` (`autocomplete` values); no paste handlers in the templates or `app.js` |
| 17 | Status messages announced without moving focus | not checked | needs a screen reader (section 7); live regions are present (`relationshipsAndTextAlternatives`) |
| 18 | Text alternatives of charts and the request strip | pass | `relationshipsAndTextAlternatives` |
| 19 | Same navigation and names | pass | one layout for all pages; `structureOfEveryScreen` finds the same navigation on every shell page |
| 20 | Filter change does not move focus | pass | `keyboardOnlyUse` |
| 21 | No time limit; toasts pause; session expiry returns | not checked in this pass | behaviour implemented in `app.js` and the sign-in flow (#59), no recorded check here |
| 22 | Page language | pass | `structureOfEveryScreen` |
| 23 | No flashing; short motion; reduce motion | pass | `motionIsShortAndStopsWithReduceMotion` (section 6.7 of the specification); no flashing content |
| 24 | Name, role, value of custom controls | pass | engine ARIA rules, 0 violations; `aria-sort` and tabs asserted in `ProblemsPageTest`, `AdminPagesTest` |
| 25 | No critical violations (NFR7) | pass | section 3; in `qopt-web` section 1 |

## 7. Not done in this pass

| Check | Why | What is needed |
|---|---|---|
| Screen reader (row 17 and the spoken output of rows 12, 13, 18) | needs a person listening to NVDA or VoiceOver; results cannot be produced by a script | owner: VoiceOver (macOS, Safari) or NVDA (Windows, Firefox) on the four screens: sign-in errors, filter change on SCR-05, the V-08 error on SCR-07, the reject dialog and the toast on SCR-09; record date, reader, browser and what was heard here |
| Windows high contrast mode | no Windows machine in this pass | owner or a later pass |
| Non-text contrast of the rendered charts (row 2) | not measured by the engine | measure the chart marks and focus ring against their backgrounds in both modes |
| Toast pause and session expiry (row 21) | not tested in this pass | add a browser test or record a manual check |

## 8. Remaining violations and follow-up

No violation remains on the four screens. Rows 8 and 17 were checked in `qopt-web` on 21 Dec 2026 (section 1.1);
four faults found there were fixed. Open items are rows 2, 14 and 21 and the screen reader pass; none is a
recorded failure.
