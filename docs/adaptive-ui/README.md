# Adaptive UI (Web/Mobile)

The interface adapts to watches, phones, tablets, desktops, 4K, ultrawide screens and foldables. Design in Figma,
implementation in the React application `qopt-web`; both use the same breakpoints. Decision:
[ADR 0014](../decisions/0014-adaptive-layout.md) (supersedes D13 "desktop first"); issues #142-#149 (label `adaptive-ui`).

- **Figma** "Query Optimizer UX":
  [08 Adaptive layouts](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=172-2),
  [09 Adaptive components](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=165-2),
  [breakpoint board](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=162-5).
- **Backup:** [PDF](../ux/adaptive/adaptive-layouts.pdf) (11 pages) and [PNG frames](../ux/adaptive/frames/).
- **Live demo:** https://qopt-demo.pages.dev (mock data; numbers on screens are examples, not measurements).

## Breakpoints
Single source: [`breakpoints.json`](../../qopt-web/src/shared/config/breakpoints.json). The same values are the Figma
variable collections "Breakpoint" and "Layout" (modes Mobile, Tablet, Desktop) and the CSS custom media in
[`breakpoints.css`](../../qopt-web/src/shared/styles/breakpoints.css); a unit test checks that they match.

| Class | Width (CSS px) | Grid | Navigation | Panes |
|---|---|---|---|---|
| Watch | < 320 | 1 column | icon row | 1, read-only status (I-11) |
| Mobile | 320-599 | 4 col, 16 px margins | top bar + bottom tab bar | 1 |
| Tablet | 600-1023 | 8 col, 24 px margins | side rail (expandable) | 1 |
| Desktop | 1024-1919 | 12 col, 24 px margins | sidebar, 200 px | 2: list, details |
| Large / 4K | ≥ 1920 | 12 col, content ≤ 1760 px, centred | sidebar | 2 |
| Ultrawide | ≥ 1920 and aspect ≥ 2:1 | 12 col, 1760 px | sidebar | 3: list, details, suggestions |
| Foldable | two viewport segments, or tablet width with aspect 4:5-5:4 | 8 col | side rail | 2, split at the fold |

On touch screens (`pointer: coarse`) every target is at least 44 x 44 px; with a mouse buttons stay 32 px. Exception:
the Administrator's five icons on the watch are 44 px high but only 36-39 px wide (see Limitations).

## Screens
| | Mobile (393 px) | Tablet (834 px) | Desktop (1440 px) |
|---|---|---|---|
| SCR-05 Problems | ![Mobile](screenshots/scr-05-iphone-15.png) | ![Tablet](screenshots/scr-05-ipad.png) | ![Desktop](screenshots/scr-05-desktop-1440.png) |
| SCR-06 Problem details | ![Mobile](screenshots/scr-06-iphone-15.png) | ![Tablet](screenshots/scr-06-ipad.png) | ![Desktop](screenshots/scr-06-desktop-1440.png) |

| Watch (198 px) | Phone landscape (863 px) | Foldable unfolded (928 px) |
|---|---|---|
| ![Watch](screenshots/scr-06-watch.png) | ![Landscape](screenshots/scr-06-pixel-7-landscape.png) | ![Foldable](screenshots/scr-06-galaxy-fold.png) |

![Ultrawide](screenshots/scr-06-ultrawide.png)

*Ultrawide 3440 x 1440 with three panes. 4K looks like desktop with centred content ([screenshot](screenshots/scr-06-4k.png)).*

How blocks reflow:
- **Tables** turn into label/value rows below 37.5 rem of container width; other tables and code scroll sideways.
- **Two-column pages** (SCR-07, SCR-09, Project settings) become one column below 52 rem (container query).
- **Dialogs** become bottom sheets on phones, actions in a sticky footer.
- **Units:** rem everywhere, `clamp()` for titles and page padding, px only for 1 px borders.

## Navigation
- **Phone:** top bar + bottom tab bar (Problems, Suggestions, Verifications, Versions, Settings, Admin for the Administrator).
  Under 360 px with five tabs, and under 448 px with six, only the active one shows its label.
- **Tablet:** side rail with icons; "Expand menu" shows labels, the choice is remembered.
- **Desktop and larger:** full sidebar (spec 3.2).
- **Watch:** icon row, read-only: "Status only. Open on a larger screen to act." (I-11).

Destinations and names are the same everywhere; Administration appears only for the Administrator (tested on all
11 devices). On phones the main form actions sit in a **sticky action bar** above the tab bar; when the on-screen
keyboard opens, the tab bar hides and the bar rises with the keyboard.

## Implementation
- **`useDevice`** ([`shared/lib/device`](../../qopt-web/src/shared/lib/device/)): reads window size, pixel ratio and
  media features (`pointer`, `hover`, colour scheme, reduced motion, contrast, viewport segments) and returns the
  width class, orientation, flags, navigation pattern and number of panes. The rules are a pure function
  (`describeDevice`, 25 unit tests); the layout switches as soon as the window changes class. CSS handles the look,
  the hook decides what is rendered.
- **Keyboard** ([`shared/lib/keyboard`](../../qopt-web/src/shared/lib/keyboard/keyboard-inset.ts)): VisualViewport sets
  `--keyboard-inset` and scrolls the focused field into view; safe-area insets on all bars.
- **Themes:** Light (accent #3554F0), Dark (#5CC8FF), System by default.
- **SCR-16 Display settings** (`/settings/display`): text size 90-150 %, theme, density, motion. Applied at once,
  stored in local storage and restored before the first paint.
- **Images:** SVG icon sprite; the sign-in picture uses `srcset` (WebP 480/960/1440), fixed aspect ratio, lazy loading.

## Tests
```bash
cd qopt-web
npm run test                 # unit tests
npm run build:demo
npm run test:adaptive        # all device projects
npx playwright test --project=iphone-se   # one device
npm run test:visual:update   # new reference images (Linux container)
```

Devices (`playwright.config.ts`): watch 198 x 242, iPhone SE, iPhone 15, Pixel 7 portrait and landscape, iPad Pro 11
portrait and landscape, Galaxy Z Fold 6, desktop 1440 x 900, 4K, ultrawide 3440 x 1440. CI runs them all.

| Check | File |
|---|---|
| Navigation, destinations, Admin visibility, 1/2/3 panes; no overflow, overlap or clipping; 44 px targets; sticky bar | `e2e/adaptive/layout.spec.ts`, `checks.ts` |
| WCAG 2.2 AA (axe) in Light and Dark | `e2e/adaptive/accessibility.spec.ts` |
| 200 % zoom and 400 % reflow | `e2e/adaptive/zoom.spec.ts` |
| 42 visual snapshots (7 screens, 3 sizes, 2 themes) | `e2e/adaptive/visual.spec.ts` |
| `useDevice`, display settings, keyboard, breakpoints | Vitest |

**Results (2026-11-25, Linux container as in CI):** 424 unit tests and all 237 Playwright tests passed, including the
visual snapshots. The checks found and fixed too-small touch targets, a tab name not matching its label "Admin"
(WCAG 2.5.3), and text overflowing on the watch.

## Where each requirement is met
Figma node ids refer to file `UJrrlZOtzOHSes5kJs2CeV`.

| Requirement | Figma | Code |
|---|---|---|
| Mobile, tablet, desktop layouts | Page 08: SCR-05 (172:16, 172:197, 172:384), SCR-06 (174:1456, 174:1653, 174:1810), SCR-09 result (175:1960, 175:2302, 175:2567), SCR-09 decision (176:3044, 176:3344, 176:3565), SCR-04 (176:3702, 176:4006, 176:4150) | `widgets/app-shell/*`, `pages/problems/*` |
| Responsive grid, no overlap | grid styles and Layout modes on every frame | `breakpoints.css`, overlap check |
| Navigation per class | tab bar, side rail, top bar on page 09 | `BottomTabBar.tsx`, `Sidebar.tsx`, `TopBar.tsx` |
| 44 px touch targets | Size=Mobile/Tablet variants on page 09 | `tokens.css` (`--touch`), target check |
| Shared breakpoints | collections 161:17709, 161:17720, board 162:5 | `breakpoints.json`, `breakpoints.test.ts` |
| Landscape, 4K, ultrawide, foldable, watch | 172:490, 172:612, 175:2674, 175:2777; 179:4102, 179:4374, 179:4635, 179:4903 | `describe-device.ts`, `ProblemsPage.module.css` |
| Automatic detection | annotations on page 08 | `use-device.ts` |
| One-hand use, keyboard | 178:3832, sticky bar on page 09, 176:3044 | `ActionBar.tsx`, `shared/lib/keyboard` |
| Components with all states | page 09: Button (54 variants), Icon button (18), Text field (12), nav items | `shared/ui/*` |
| Light/Dark, display settings | Dark 172:690, 172:812, 175:2884, 175:2993, 178:4067; SCR-16 178:3942, 178:4191 | `shared/lib/display`, `features/display-settings` |
| Contrast ≥ 4.5:1 | all 1,252 texts: min 4.99:1 Light, 5.89:1 Dark | axe in Light and Dark |
| Relative units, images, zoom, safe areas | vector icons on page 09 | `*.module.css`, `sprite.svg`, `zoom.spec.ts` |
| Tests in CI | - | `playwright.config.ts`, `.github/workflows/ci.yml` |

## Limitations
- Only Chromium with device emulation; Safari/WebKit and real devices not tested. The on-screen keyboard and
  Ctrl + zoom cannot be emulated in Playwright, so they are covered indirectly.
- Foldables are detected by the viewport segments API or by a nearly square tablet window; such a tablet window also
  gets two panes.
- Stacked table rows use `display: block`; some screen readers stop announcing them as a table.
- On the phone, SCR-05 in Figma hides filters behind a "Filters" button; the application shows the filter bar.
- Watch icons for the Administrator are 36-39 px wide: below the 44 px rule, above the WCAG 2.5.8 minimum of 24 px.
- Visual snapshots run on Linux only (elsewhere with `VISUAL=1`).
