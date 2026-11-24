# ADR 0014: Adaptive layout for every device class

- Status: accepted (owner's brief for the Adaptive UI criterion, 2026-11-24)
- Date: 2026-11-24
- Deciders: owner
- Supersedes decision D13 of the UX specification ("Desktop first, from 1280 px"). Amends D2 and D19 (the detail pane
  on Problems opens from the desktop class, 1024 px, instead of 1280 px) and the navigation pattern table of section
  3.2 (one sidebar on every page). ADR 0011 (React SPA) stays.

## Context
The UX specification designed the platform for a desk: 1440 x 900 frames, support from 1280 px, reflow only as an
accessibility fallback at 400 % zoom (D13). The university "Adaptive UI (Web/Mobile)" criterion for the materials
due 2026-11-25 (wording given by the owner) asks, at its maximum level, for a design in Figma and an implementation
that adapt to phones, tablets, desktops, large and 4K screens, ultrawide and foldable screens and very narrow
screens, with breakpoints shared between design and code, automatic detection of the device, touch-friendly
targets, one-hand use, Light and Dark themes with a user override, display settings and tests on emulated devices.

Constraints: one developer; one day to the deadline; the research part must not slip; the Figma file
"Query Optimizer UX" (`UJrrlZOtzOHSes5kJs2CeV`) and the UX specification stay the source of truth; roles of
section 3.3 must hold at every width (Administration only for the Administrator).

## Options
| Criterion | A. Keep desktop first, reflow only | B. Adaptive: one layout per device class | C. Separate mobile application |
|---|---|---|---|
| Meets the criterion | No | Yes | Yes |
| Interfaces to keep in line with the specification | 1 | 1 | 2 |
| Effort | none | about one day (shared components, CSS) | weeks |
| Risk for the research part | none | low (no server change) | high |

## Decision
Option B. One SPA and one Figma component set adapt by **device class**. Breakpoints are defined once, in
`qopt-web/src/shared/config/breakpoints.json`, and the same values are the Figma variable collection "Breakpoint"
(page 01). Widths are CSS pixels (1 rem = 16 px):

| Class | Width | Navigation | Content panes |
|---|---|---|---|
| Watch | under 320 | icon row at the top | 1, read-only status view; actions say "Open on a larger screen" |
| Mobile | 320 to 599 | top bar (project, account) and a bottom tab bar, at most 5 destinations | 1; list -> full page |
| Tablet | 600 to 1023 | side rail with icons, can be expanded to labels | 1 (2 on a foldable, see below) |
| Desktop | 1024 to 1919 | full sidebar, 200 px | 2: list and detail pane on Problems |
| Large and 4K | 1920 and wider | full sidebar | 2; content limited to 1760 px and centred |
| Ultrawide | 1920 and wider with aspect ratio 2:1 or wider (21:9 screens) | full sidebar | 3: list, details, suggestions |
| Foldable, unfolded | two viewport segments, or tablet width with an aspect ratio between 4:5 and 5:4 | side rail | 2, split at the fold |

- **Navigation keeps the same five destinations** and names everywhere (section 3.2): Problems, Suggestions,
  Verifications, Project settings, Administration (only for the Administrator, on every class).
- **Detection** in one hook, `useDevice`, from media queries (width class, orientation, aspect ratio, pointer,
  hover, colour scheme, reduced motion, contrast) and `devicePixelRatio`; the shell picks the navigation and the
  number of panes from it. Components adapt with container queries to the space they get, pages with media queries.
- **Touch:** on a coarse pointer every target is at least 44 x 44 px; primary actions sit in a sticky bar in the
  bottom third of the screen, which stays above the on-screen keyboard (VisualViewport).
- **Display settings** (new screen SCR-16 "Display settings", reached from the account menu): text and layout scale
  90 to 150 %, colour scheme (System, Light, Dark), density (Comfortable, Compact), motion (System, Reduce). Saved in
  local storage on the device; applied without reload. Not personal data.
- **Units:** relative units (rem, %, dvh, clamp()); pixels only for hairline borders.

## Consequences
- Easier: the platform can be checked on a phone or a tablet (for example a running verification); the usability
  sessions of section 9 can include a phone task.
- Harder: every new screen needs a check on each class; the Playwright device projects and the overlap and target
  checks catch regressions (`qopt-web/e2e/adaptive/`).
- Risk: dense tables (Problems, Verifications) do not fit a phone as tables; they become lists of rows with the same
  columns as label and value pairs below 600 px of container width. Code blocks keep horizontal scrolling (allowed by
  WCAG 1.4.10).
- The UX specification gets decision D23 (this ADR), screen SCR-16, the breakpoint table in 6.4 and Figma page
  "08 Adaptive layouts"; documentation in `docs/adaptive-ui/README.md`.
