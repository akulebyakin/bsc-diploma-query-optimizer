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
| 05 Screens | SCR-01 to SCR-14 with all states (90 frames in 14 sections) and a "Dark mode (preview)" section with 6 frames | done (#56, #79); ERR-09 rejected and S-02 added |
| 06 Prototype | 34 frames, start points SC1 Connect, SC2 Verify, SC3 Decide; Smart Animate transitions (6.7) | done (#57); motion added |
| 07 Accessibility | Four annotated boards (focus order, landmarks, headings, target sizes) and the checklist of section 12 as a board | done (#63) |

## Foundations
- **Variables.** Collection `Color` (modes **Light** and **Dark**, 31 variables; new roles `color/indicator` for selection and progress marks and `color/overlay/scrim` for dialog scrims), collection `Typography` (font family and style variables used by every text style), `Spacing` (4, 8, 12, 16, 24, 32, 48), `Radius` (control 4, card 6, chip 999), `Size` (button heights 32 and 40, icon 16 and 20, sidebar 200, detail pane 368, summary column 340, minimum target 24). Every variable has an explicit scope and the web code syntax `var(--color-text-primary)`.
- **Names.** Token `color.text.primary` is the variable `color/text/primary`; the hover token `color.action.primary.hover` is `color/action/primary-hover`, because a Figma group and a variable cannot share a name. `color/text/on-action` (#FFFFFF) is the white text and icons on primary and danger buttons; the specification lists it only in the contrast table.
- **Text styles.** `type/display`, `type/title`, `type/subtitle`, `type/metric`, `type/body`, `type/body-strong`, `type/caption`, `type/caption-strong`, `type/code` (Geist and Geist Mono). `type/caption-strong` (12/16, Medium) is used for chip labels and table header labels; it is a weight variant of `type/caption`.
- **Effect style.** `shadow/overlay` for dialogs, toasts and menus only. **Grid style.** `grid/desktop-1440`: 12 columns, 16 px gutters, 24 px offset.
- **Contrast board.** The 27 pairs and ratios printed by `python3 docs/ux/tools/contrast.py`, each drawn with the variables it uses.

## Components (page 02)
Icon set (37 Lucide icons, 16 px, 1.5 px stroke), Button (4 variants x 2 sizes x 6 states), Chip (one set, `Kind` x `Value`, 21 values), Banner (4 tones), Toast (2 tones), Example tag, Text field (3 types x 6 states), Number field with steppers, Icon button, Select, Text area with counter, Checkbox, Checkbox group, Table header cell, Table cell, Share of time, Problem row (full and compact layouts), Skeleton, Code block (plain, diff, call path), Metric row, Tab and the tab list, Filter and Filter bar, Empty state, Progress, Project switcher, Sidebar (5 active states), Page header, Dialog (confirm, form), Query strip, Suggestion card, Detail pane, two result charts.

States: default, hover, focus-visible, pressed and disabled on every control that can take them (buttons, icon button, tab, filter, select, project switcher); text inputs have default, hover, focus-visible, error, read-only and disabled; checkboxes default, hover, focus-visible and disabled; loading, error, selected and open where 6.5 lists them. Focus-visible is a 2 px `color/action/primary` ring with a 2 px gap everywhere.

Every component set has a description (purpose, screens, reason) and a Figma annotation with the rule it follows (for example "Rule: never colour alone, icon + word"). Annotations are used because the plugin interface cannot create Figma comments.

## How it was checked
- Each component group was screenshotted in Figma after it was built and fixed until nothing was clipped, overlapping or misaligned.
- A script over page 02 checked 1,726 solid fills and strokes: every one is bound to a colour variable (after binding 63 leftover default fills in the icon board). Effects are not colour tokens in 6.2: the pressed inner shadow and `shadow/overlay` use a fixed neutral shadow colour; the focus ring's colours are bound to `color/bg/surface` and `color/action/primary`.
- Contrast values on the board are copied from the script output; the script passes (exit code 0).

## Screens (page 05)
Every frame is 1440 x 900, built only from page 02 components and the variables of page 01 (a script found no unbound colour on page 05), carries the tag "Example values, not measurements" and an annotation `Step: ... | Story: ... | Why: ...` followed by the message ID, the interactions and the example values; every one of the 96 annotations on page 05 (and their copies on page 06) has all three parts. The sidebar shows "Administration" only for the Administrator role (Sidebar property `Show Administration`, section 3.3), and the avatar initials match the signed-in user of the frame (A. P., D. K., M. S.). Frame names follow `SCR-xx Name / State`, with the message ID in the state.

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
| SCR-09 Verification result | Improves (Developer); Improves (Tech lead); No meaningful effect; Makes it worse; Inconclusive (I-08); Accept dialog; Reject V-10; Reject V-11; ERR-09 (accepted); ERR-09 (rejected); S-04; S-05; Details expanded; C-04 |
| SCR-10 Suggestions | Filled; E-06 |
| SCR-11 Verifications | Filled; E-07 |
| SCR-12 Database copies | Filled (DBA); Filled (Developer); E-08; Add database copy; V-12; ERR-14; ERR-15 |
| SCR-13 Users | Filled; Add user; V-01, V-13, V-14, V-15; V-02; ERR-16; C-05; I-09 |
| SCR-14 System pages | ERR-17; ERR-18; ERR-19 |

Library additions made for the screens: Dialog variants access key, add user and add database copy; Code block variants settings and call path; Verdict summary (4 verdicts); one chart variant per verdict; Text field counter (`Show counter`); Page header properties `Third level` and `Show action`; Sidebar `Active=None` (SCR-02, SCR-14); Chip `Generated, not tested` (AI assistant).

**Example values that are not in the specification** (shown only as examples, marked on the frames): the second Problems row summary, the full-scan query, plan, and index suggestion, the I-05 reason, the write-query suggestion of I-06, the AI assistant text, the metric values and run data of the No meaningful effect, Makes it worse and Inconclusive results (chosen to follow the ADR 0006 rules: neutral range inside 0.95-1.05, worse range above 1.05, inconclusive baseline variation above 10%), the run-order seed and added latency in Conditions of the run, list rows on SCR-10, SCR-11, SCR-12, SCR-13 (masked names, example.org e-mail addresses), and the version numbers in ERR-15. The access key is always masked. Run conditions follow ADR 0005 (3 warm-up runs, 2 CPUs, 2 GB, postgres:18.0 pinned by digest).

## Light and Dark modes (D20)
Every colour on pages 01, 02 and 05 is a `Color` variable, so a frame switches mode by setting the `Color` collection mode on the frame (Figma: frame > Variable modes > Color > Dark). The default is Light. Section "Dark mode (preview)" on page 05 holds six page 05 frames in Dark (SCR-01, SCR-05 with the detail pane, SCR-07 V-08, SCR-08 running, SCR-09 tech lead and its Accept dialog). The accent (`color/action/primary`) is used only for primary buttons and the focus ring; navigation, selected rows and tabs, checkboxes, progress and the share-of-time bar use neutral tokens. Borders are 1 px; the soft `shadow/overlay` remains only on dialogs, toasts and menus, always with a border. Radius: 6 px controls and badges, 8 px cards and dialogs. Fonts are the same in both modes.

The three directions shown for the choice are kept as images in `figma/directions/`; the direction page and its extra variable modes were removed from the file after the choice.

## Prototype (page 06)
Start points (open in the Figma prototype viewer; signing in with access to the file is needed while sharing is unchanged):
- [SC1 Connect](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-3&starting-point-node-id=64%3A3): SCR-01 -> SCR-02 (E-01) -> SCR-03 form -> access key -> SCR-04 waiting -> I-04 -> S-03 -> SCR-05. Branches: ERR-01, ERR-03, C-01.
- [SC2 Verify](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-240&starting-point-node-id=64%3A240): SCR-05 -> detail pane -> SCR-06 -> SCR-07 -> SCR-08 -> SCR-09 Improves. Branches: E-04, V-08, ERR-05, C-03, ERR-10, Inconclusive (back to SCR-06).
- [SC3 Decide](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-570&starting-point-node-id=64%3A570): SCR-10 -> SCR-09 tech lead -> details -> Accept -> S-04, or Reject (V-10) -> S-05. Branches: ERR-09; Inconclusive with I-08 is reachable from SC2.

**How to view:** open a start point, click buttons and rows as a user would. Timed steps advance by themselves (SCR-04 waiting 4 s; SCR-08 step 3 for 3 s, then step 4 for 3 s). Error branches use hotspots named in the frame's annotation (Dev Mode or the annotation layer), for example "click the Password label to see ERR-01". The sidebar and breadcrumbs work on every frame. Frames on page 06 are copies of page 05 frames with the same names and annotations, plus a "Prototype:" annotation.

Interactive components: Button (hover, press), Icon button, Tab, Filter and Checkbox change variant on hover. Dialogs are full frames with a scrim, so the click path stays a simple navigation.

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

Charts and numbers are not animated. Figma has no "reduce motion" setting for prototypes; the rule is in the build.
A frame export of the prototype was not possible: the export of the Figma connection renders keyframe animation only,
not prototype transitions, so the recording in the pull request shows the same transitions in the build.

Checked with a script: 238 navigation links on 34 frames, no frame without an outgoing link, every frame except the SC1 start is reachable.

## Exports
- `figma/foundations.png`: page 01 at 1x (1440 x 3527 px).
- `figma/components.png`: page 02 at 1x (7337 x 6368 px). The issue asks for 2x; 2x of page 02 would be about 14,700 px wide, so 1x is committed. Open the Figma file for detail.
- Three more key frames for the PDF: `SCR-05 Problems - Loading`, `SCR-05 Problems - E-04 Filters match nothing`, `SCR-02 Projects - E-01 No projects (Administrator)`.
- `figma/scenarios.png`, `figma/navigation.png`: pages 03 and 04 at 1x.
- `figma/screens/dark/*.png`: the 6 Dark preview frames at 1x.
- `figma/accessibility/checklist.png`: the checklist of section 12 as a board on page 07 (Design and Build status and evidence per row).
- `figma/accessibility/*.png`: the four boards of page 07 (issue #63): SCR-01, SCR-05 with the detail pane, SCR-07 and SCR-09 (tech lead), each a copy of the page 05 frame with an annotation layer (numbered focus order in document order, landmarks, heading levels, text alternatives) and a notes panel (accessible names, target sizes, other checks, measured text contrast). Contrast of every text layer on these frames and on their Dark previews was computed in Figma from the resolved `Color` variables: 9 frames, lowest 5.30:1 (Light) and 5.89:1 (Dark), no text under 4.5:1. Where the build differs from the frame (breadcrumb links, details summaries of SCR-09, no Copy on the SCR-07 change block), the notes say so.
- `figma/screens/*.png`: 20 key frames of page 05 at 1x (1440 x 900), file names = frame names with " / " written as " - " (SCR-01 Default, V-01 and V-03, ERR-01; SCR-03 V-05, access key; SCR-04 waiting, S-03; SCR-05 filled, problem selected, ERR-11; SCR-06 N+1; SCR-07 prefilled, V-08, ERR-05 DBA; SCR-08 running, ERR-10; SCR-09 Improves tech lead, Inconclusive, Reject V-10, details expanded). The export interface of the Figma connection returns at most the node's own size, so 2x was not possible; all 90 frames are in the file.

## Known limitations
- Icons are drawn from the Lucide outlines at 16 px; the product uses the SVG files of the Lucide package directly (#59).
- Tabular figures: Figma text styles cannot switch on OpenType features through the plugin interface; the product sets `font-variant-numeric: tabular-nums` in CSS.
- Suggestion kinds use the glossary names "Add index", "Fix repeated queries" and "Rewrite query" (decision D21, issue #55): the Chip set variants `Kind=Suggestion kind` carry these values, so every card on pages 02 and 05-07 shows them.
- Frames with the Cancel verification action (SCR-08) depend on open decision O1; the C-04/C-03 dialogs follow the specification texts.

## Adaptive layouts (pages 08 and 09, issue #148, D23)
- **Breakpoints:** variable collection "Breakpoint" (watch-max 319, mobile-min 320, tablet-min 600, desktop-min 1024, large-min 1920, content-max 1760, ultrawide-min-aspect 2, foldable aspect 0.8-1.25, touch target 44; each with a description) and "Layout" with modes Mobile, Tablet, Desktop (columns 4/8/12, margins 16/24/24, gutter 16, navigation width 0/72/200, control height 44/44/32); grid styles grid/mobile, grid/tablet, grid/desktop; documented on the [breakpoint board of page 01](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=162-5). The same values are `qopt-web/src/shared/config/breakpoints.json`.
- **[Page 08 Adaptive layouts](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=172-2):** 31 frames. Mobile 390 x 844, Tablet 834 x 1194 and Desktop 1440 x 900 of SCR-05, SCR-06, SCR-09 result, SCR-09 decision (Reject, bottom sheet on mobile) and SCR-04 connection; landscape (Mobile 844, Tablet 1194) of SCR-05 and SCR-09; 4K 3840, ultrawide 3440 (three panes), foldable 928 unfolded, watch 198; SCR-03 with the keyboard open; SCR-16 Display settings; Dark versions of SCR-05, SCR-09 and SCR-16. Every frame has its grid style, the Color and Layout modes, a label, the example tag above it and an annotation on the adaptive behaviour. Node ids: [`docs/adaptive-ui/README.md`](../adaptive-ui/README.md#where-each-requirement-is-met).
- **[Page 09 Adaptive components](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=165-2)** (a new page, page 02 is full): Button (Variant x Size Mobile/Tablet/Desktop x 6 states, 54 variants), Icon button (18, with selected), Text field (12, with error), Tab bar item, Bottom tab bar (with "Show Administration" and a narrow variant), Rail item, Side rail (collapsed, expanded), Top app bar, Sticky action bar, Problem row card, Choice option; 10 new icons as vector components. Mobile and Tablet controls are 44 px high.
- **Fixes:** ERR-10 (27:3854, and the page 06 copy 64:465) no longer clips "2,048 MB"; SCR-05 (22:262, 54:11932, page 06 copy 64:263) no longer cuts the second suggestion card; the suggestion change text in the Suggestion card component (13:583) wraps; the chart components (28:1151, 28:1152) stretch with their width.
- **Checks:** contrast of all 1,252 texts on page 08 from the resolved variables: lowest 4.99:1 (Light), 5.89:1 (Dark); page 09 has no text under 4.5:1 (disabled states excluded, as WCAG allows). The muted text on a selected row at 4.47:1 was not found: the selected Problems row already uses `color/text/secondary`. Every control on the 19 mobile and tablet frames is at least 44 x 44 px.
- **Exports:** `adaptive/frames/*.png` (31 frames at 1x), `adaptive/adaptive-components.png`, `adaptive/breakpoints-and-adaptive-grid.png`, and [`adaptive/adaptive-layouts.pdf`](adaptive/adaptive-layouts.pdf) (page 08 rows with annotations and page 09). The Figma connection cannot save a PDF export, so the PDF is assembled from the exported PNGs.
- **Differences from the build:** the phone frame of SCR-05 groups the filters behind a "Filters" button, the application shows the filter bar wrapped over two lines.

