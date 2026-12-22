# Figma file "Query Optimizer UX"

Link: https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV (in the owner's Figma team; sharing settings unchanged).
The file `Vimh7iafmGz68qtNv89SKx` (BA-block mockups, Appendix B.5) is not changed.

Built from `ux-specification.md` section 6: Workbench layout (decision D19, PR #69) in the modern developer-tool style with Light and Dark modes (decision D20, issue #79).

## Pages
| Page | Content | Status |
|---|---|---|
| 00 Cover and index | Title, how to read, legend of IDs, links to every page and to the specification | done (#55) |
| 01 Foundations | Colour variables with descriptions, contrast board (27 pairs), text styles, grid style and the three layouts, spacing, radius, shadow | done (#55) |
| 02 Components | Every component of 6.5 with variants, states, description and a rule annotation; Lucide icon set | done (#55) |
| 03 Scenarios | SC1-SC3 step cards with alternative and error branches; every screen name links to its frame | done (#57) |
| 04 Navigation | Sitemap linked to frames, page states (3.4), role matrix (3.3) | done (#57) |
| 05 Screens | SCR-01 to SCR-14 with all states (93 frames in 14 sections) and a "Dark mode (preview)" section with 6 frames | done (#56, #79); ERR-09 rejected and S-02 added |
| 06 Prototype | 34 frames, start points SC1 Connect, SC2 Verify, SC3 Decide; Smart Animate transitions (6.7) | done (#57); motion added |
| 07 Accessibility | Four annotated boards (focus order, landmarks, headings, target sizes) and the checklist of section 12 as a board | done (#63) |

## Foundations
| Item | Content |
|---|---|
| Variables | `Color` (Light, Dark; 31, incl. `color/indicator`, `color/overlay/scrim`), `Typography`, `Spacing` (4-48), `Radius` (control 4, card 6, chip 999), `Size` (buttons 32/40, icons 16/20, sidebar 200, pane 368, summary 340, target 24); each scoped, code syntax `var(--color-text-primary)` |
| Names | token `color.text.primary` = variable `color/text/primary`; hover `color/action/primary-hover` (a group and a variable cannot share a name); `color/text/on-action` #FFFFFF |
| Text styles | `type/headline` (56/62, the answer on SCR-09), `type/display`, `title`, `subtitle`, `metric`, `body`, `body-strong`, `caption`, `caption-strong` (12/16 Medium: chips, table headers), `code`; Geist, Geist Mono |
| Effect, grid | `shadow/overlay` (dialogs, toasts, menus); `grid/desktop-1440`: 12 columns, 16 gutter, 24 offset |
| Contrast board | 27 pairs from `python3 docs/ux/tools/contrast.py`, drawn with their variables |

## Components (page 02)
Icon set (37 Lucide icons, 16 px, 1.5 px stroke), Button (4 variants x 2 sizes x 6 states), Chip (one set, `Kind` x `Value`, 21 values), Banner (4 tones), Toast (2 tones), Example tag, Text field (3 types x 6 states), Number field with steppers, Icon button, Select, Text area with counter, Checkbox, Checkbox group, Table header cell, Table cell, Share of time, Problem row (full and compact layouts), Skeleton, Code block (plain, diff, call path), Metric row, Tab and the tab list, Filter and Filter bar, Empty state, Progress, Project switcher, Sidebar (5 active states), Page header, Dialog (confirm, form), Query strip, Suggestion card, Detail pane, two result charts.

| States | Components |
|---|---|
| default, hover, focus-visible, pressed, disabled | buttons, icon button, tab, filter, select, project switcher |
| default, hover, focus-visible, error, read-only, disabled | text inputs |
| default, hover, focus-visible, disabled | checkboxes |
| loading, error, selected, open | where 6.5 lists them |

Focus-visible: 2 px `color/action/primary` ring, 2 px gap. Each component set has a description and an annotation with
its rule (e.g. "never colour alone, icon + word"); annotations, because the plugin interface cannot create comments.

## How it was checked
| Check | Result |
|---|---|
| Screenshot of each component group | fixed until nothing clipped, overlapped or misaligned |
| Fills and strokes on page 02 | 1,726, all bound to colour variables (63 leftover icon fills bound); shadows use a fixed neutral colour |
| Contrast board | copied from the script output; script exit 0 |

## Screens (page 05)
| Rule for every frame | |
|---|---|
| Size, parts | 1440 x 900; only page 02 components and page 01 variables (no unbound colour found) |
| Tag, annotation | "Example values, not measurements"; `Step: ... \| Story: ... \| Why: ...` + message ID, interactions, example values (all 96 checked) |
| Role details | "Administration" only for Administrator (3.3); avatar initials match the user (A. P., D. K., M. S.) |
| Name | `SCR-xx Name / State`, message ID in the state |

| Screen | Frames (states) |
|---|---|
| SCR-01 Sign in | Default; V-01 and V-03; V-02; ERR-01; ERR-02; I-01; I-02 |
| SCR-02 Projects | Filled (Administrator); Filled (Developer); E-01; E-02 |
| SCR-03 Register project | Form; V-04; V-05; ERR-03; Submitting; Access key and S-01; Access key and ERR-04; C-01 |
| SCR-04 Connection | Waiting (Developer); I-04; S-03; Administrator view; C-02 |
| SCR-05 Problems | Filled; Problem selected (detail pane); Loading; E-03; E-04; E-05; ERR-11; I-03; S-02 Copied |
| SCR-06 Problem details | N+1 with suggestions; Full table scan with plan expanded; I-05; I-06; AI assistant turned on |
| SCR-07 Verify suggestion | Prefilled; V-07; V-08; V-09; ERR-05 (Developer); ERR-05 (DBA); ERR-06; ERR-07; ERR-08; Submitting |
| SCR-08 Verification progress | Queued; Running step 3 of 4; C-03; ERR-10; ERR-12; I-07; ERR-13 |
| SCR-09 Verification result | Improves (Developer); Improves (Tech lead); No meaningful effect; Makes it worse; Inconclusive (I-08); Accept dialog; Reject V-10; Reject V-11; ERR-09 (accepted); ERR-09 (rejected); S-04; S-05; Details expanded (Measured runs); Plans, Conditions and History tabs; C-04. One column (ADR 0069) |
| SCR-10 Suggestions | Filled; E-06 |
| SCR-11 Verifications | Filled; E-07 |
| SCR-12 Database copies | Filled (DBA); Filled (Developer); E-08; Add database copy; V-12; ERR-14; ERR-15 |
| SCR-13 Users | Filled; Add user; V-01, V-13, V-14, V-15; V-02; ERR-16; C-05; I-09 |
| SCR-14 System pages | ERR-17; ERR-18; ERR-19 |

Library additions made for the screens: Dialog variants access key, add user and add database copy; Code block variants settings and call path; Verdict summary (4 verdicts); one chart variant per verdict; Text field counter (`Show counter`); Page header properties `Third level` and `Show action`; Sidebar `Active=None` (SCR-02, SCR-14); Chip `Generated, not tested` (AI assistant).

**Example values not in the specification** (marked on the frames): second Problems row, full-scan query, plan and
index suggestion, I-05 reason, I-06 write suggestion, AI text, metrics of the No effect / Worse / Inconclusive results
(following ADR 0006: neutral 0.95-1.05, worse > 1.05, inconclusive baseline variation > 10 % without a clear effect), run seed and latency,
list rows of SCR-10..13 (masked names, example.org), versions in ERR-15. Access key always masked; run conditions per
ADR 0005 (3 warm-ups, 2 CPUs, 2 GB, postgres:18.0 by digest).

## Light and Dark modes (D20)
| Item | Rule |
|---|---|
| Switching | set the `Color` mode on the frame (Variable modes > Color > Dark); default Light |
| Dark preview (page 05) | SCR-01, SCR-05 with pane, SCR-07 V-08, SCR-08 running, SCR-09 tech lead and its Accept dialog |
| Accent | only primary buttons and focus ring; navigation, selection, checkboxes, progress, share bar are neutral |
| Shape | 1 px borders; `shadow/overlay` only on dialogs, toasts, menus; radius 6 controls, 8 cards and dialogs; same fonts |
| Directions | the three candidates kept as images in `figma/directions/`; removed from the file after the choice |

## Prototype (page 06)
Start points (open in the Figma prototype viewer; signing in with access to the file is needed while sharing is unchanged):
- [SC1 Connect](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-3&starting-point-node-id=64%3A3): SCR-01 -> SCR-02 (E-01) -> SCR-03 form -> access key -> SCR-04 waiting -> I-04 -> S-03 -> SCR-05. Branches: ERR-01, ERR-03, C-01.
- [SC2 Verify](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-240&starting-point-node-id=64%3A240): SCR-05 -> detail pane -> SCR-06 -> SCR-07 -> SCR-08 -> SCR-09 Improves. Branches: E-04, V-08, ERR-05, C-03, ERR-10, Inconclusive ("Verify again with more runs" back to SCR-07).
- [SC3 Decide](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-570&starting-point-node-id=64%3A570): SCR-10 -> SCR-09 tech lead -> measured runs -> Accept -> S-04, or Reject (V-10) -> S-05. Branches: ERR-09 (click "Accept this fix?"); Inconclusive with I-08 is reachable from SC2.

**How to view:** click as a user would. Timed steps advance alone (SCR-04 waiting 4 s; SCR-08 steps 3 and 4, 3 s each).
Error branches: hotspots named in the frame's annotation (e.g. "click the Password label to see ERR-01"). Page 06
frames are copies of page 05 plus a "Prototype:" annotation. Button, Icon button, Tab, Filter, Checkbox change variant
on hover; dialogs are full frames with a scrim.

**Transitions (section 6.7, D22).** The values are the CSS motion tokens of the build:
| Where | Transition |
|---|---|
| SCR-05 row -> detail pane, Close details -> list | Smart Animate 200 ms, ease out: the pane slides in by 16 px and fades in, the table narrows (the list frame holds the pane at opacity 0, 16 px to the right, under the table) |
| Accept and Reject -> dialog; dialog -> back | Smart Animate 180 ms, ease out: the scrim fades, the dialog fades and grows from 96 % (the tech lead frame holds the dialog at opacity 0 and 96 %) |
| Dialog -> S-04 / S-05 | Smart Animate 200 ms, ease out: dialog and scrim fade out, the toast rises by 16 px and fades in |
| Banners ERR-09, ERR-10 | Smart Animate 200 ms, ease out: the banner fades in, the content below moves down |
| SCR-08 step 3 -> step 4 -> result | Smart Animate 200 ms, ease in and out between the steps; ease out into the result, where the verdict fades in |
| Measured runs: expand and collapse | Smart Animate 200 ms, ease in and out |
| Button and icon button | Hover and press: Smart Animate 120 ms, ease out (component variants on page 02) |
| Other page changes | Dissolve 200 ms, ease out |

Charts and numbers are not animated; "reduce motion" lives in the build (Figma prototypes have no such setting). The
connector exports keyframes only, so the PR recording shows the build. Script check: 238 links on 34 frames, every
frame has an outgoing link and is reachable (except the SC1 start).

## Exports
All at 1x (the connector cannot export 2x; full detail in the file).

| File | Content |
|---|---|
| `figma/foundations.png`, `figma/components.png` | pages 01 (1440 x 3527) and 02 (7337 x 6368) |
| `figma/scenarios.png`, `figma/navigation.png` | pages 03 and 04 |
| `figma/screens/*.png` | 20 key frames of page 05 plus Loading, E-04, E-01 for the PDF; names = frame names with " / " → " - " |
| `figma/screens/dark/*.png` | 6 Dark previews |
| `figma/accessibility/*.png` | 4 annotated boards of page 07 (SCR-01, SCR-05 + pane, SCR-07, SCR-09 tech lead): focus order, landmarks, headings, text alternatives, notes. Text contrast on 9 frames: lowest 5.30:1 Light, 5.89:1 Dark; SCR-09 after ADR 0069: 5.71:1 and 7.95:1. Build differences noted |
| `figma/accessibility/checklist.png` | the section 12 checklist as a board |

## Known limitations
| Item | Note |
|---|---|
| Icons | drawn from Lucide outlines; the product uses Lucide SVGs (#59) |
| Tabular figures | not settable through the plugin; product uses `font-variant-numeric: tabular-nums` |
| Suggestion kinds | glossary names "Add index", "Fix repeated queries", "Rewrite query" (D21) on every card |
| Cancel verification (SCR-08) | depends on open decision O1; C-03/C-04 follow the specification texts |

## Adaptive layouts (pages 08 and 09, issue #148, D23)
| Item | Content |
|---|---|
| Breakpoints | collection "Breakpoint" (watch-max 319, mobile-min 320, tablet-min 600, desktop-min 1024, large-min 1920, content-max 1760, ultrawide aspect 2, foldable 0.8-1.25, target 44) and "Layout" (Mobile/Tablet/Desktop: columns 4/8/12, margins 16/24/24, gutter 16, nav 0/72/200, control 44/44/32); [board on page 01](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=162-5); same values in `qopt-web/src/shared/config/breakpoints.json` |
| [Page 08](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=172-2) | 31 frames: Mobile 390, Tablet 834, Desktop 1440 of SCR-04, 05, 06, 09 result and decision; landscape; 4K, ultrawide (three panes), foldable, watch; keyboard open; SCR-16; Dark of SCR-05, 09, 16. Node ids: [`docs/adaptive-ui/README.md`](../adaptive-ui/README.md#where-each-requirement-is-met) |
| [Page 09](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=165-2) | Button (54 variants), Icon button, Text field, tab bar, side rail, top app bar, sticky action bar, row card, choice option; 10 icons; Mobile/Tablet controls 44 px |
| Fixes | ERR-10 no longer clips "2,048 MB"; SCR-05 second suggestion card not cut; suggestion text wraps; charts stretch |
| Checks | 1,252 texts on page 08: lowest 4.99:1 Light, 5.89:1 Dark (SCR-09 redrawn 22 Dec 2026: 5.71:1 and 7.95:1); page 09 none under 4.5:1; every control on 19 mobile/tablet frames ≥ 44 x 44 |
| Exports | `adaptive/frames/*.png` (31), `adaptive/adaptive-components.png`, `adaptive/breakpoints-and-adaptive-grid.png`, [`adaptive/adaptive-layouts.pdf`](adaptive/adaptive-layouts.pdf) (assembled from PNGs) |
| Build difference | phone SCR-05 groups filters behind "Filters"; the app wraps the filter bar over two lines |
