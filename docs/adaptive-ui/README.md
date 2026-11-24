# Adaptive UI (Web/Mobile)

The Query Optimizer interface adapts to watches, phones, tablets, desktops, large and 4K screens, ultrawide screens
and foldables. The design is in Figma, the implementation is the React application `qopt-web`, and both use the same
breakpoints. Decision: [ADR 0014](../decisions/0014-adaptive-layout.md) (supersedes D13 "desktop first"); issues
#142-#149 (label `adaptive-ui`).

- **Figma:** file "Query Optimizer UX",
  [page 08 Adaptive layouts](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=172-2),
  [page 09 Adaptive components](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=165-2),
  [breakpoint board on page 01](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=162-5).
- **PDF backup** of page 08 and the component page: [`docs/ux/adaptive/adaptive-layouts.pdf`](../ux/adaptive/adaptive-layouts.pdf)
  (11 pages); every frame as PNG in [`docs/ux/adaptive/frames/`](../ux/adaptive/frames/).
- **Live demo:** https://qopt-demo.pages.dev (mock data; open it on a phone or resize the window).

All numbers on the screens are example values of the demo data, not measurements.

## Breakpoints
Defined once in [`qopt-web/src/shared/config/breakpoints.json`](../../qopt-web/src/shared/config/breakpoints.json); the
same values are the Figma variable collection "Breakpoint" (with descriptions) and the "Layout" collection with the
modes Mobile, Tablet and Desktop (columns, margins, gutters, navigation width, control height). CSS reads them as
custom media from [`styles/breakpoints.css`](../../qopt-web/src/shared/styles/breakpoints.css) (PostCSS
`postcss-custom-media`); a unit test fails if the two copies differ.

| Class | Width (CSS px) | Grid | Navigation | Panes | Custom media |
|---|---|---|---|---|---|
| Watch | under 320 | 1 column | icon row at the top | 1, read-only status view (I-11) | `--watch` |
| Mobile | 320-599 | 4 columns, 16 px margins | top bar + bottom tab bar (at most 5) | 1 | `--mobile-only` |
| Tablet | 600-1023 | 8 columns, 24 px margins | side rail, can be expanded | 1 | `--tablet-only` |
| Desktop | 1024-1919 | 12 columns, 24 px margins | full sidebar, 200 px | 2: list and detail pane | `--desktop-up` |
| Large and 4K | 1920 and wider | 12 columns, content at most 1760 px, centred | full sidebar | 2 | `--large-up` |
| Ultrawide (21:9) | 1920 and wider, aspect ratio 2:1 or wider | 12 columns, 1760 px | full sidebar | 3: list, details, suggestions | `--ultrawide` |
| Foldable, unfolded | two viewport segments, or tablet width with aspect ratio 4:5 to 5:4 | 8 columns | side rail | 2, split at the fold | `--foldable` |

Touch screens (`pointer: coarse`, custom media `--touch`): every target is at least 44 x 44 px; with a mouse buttons
stay 32 px as in the desktop design (spec 6.4). One exception: on a watch the Administrator's five section icons
share the 198 px row in equal columns, 44 px high and at least 36 px wide with no gap between them, because five
44 px squares (220 px) would wrap onto a second line (see Limitations).

## Layout at each breakpoint
| | Mobile (iPhone 15, 393 px) | Tablet (iPad Pro 11, 834 px) | Desktop (1440 px) |
|---|---|---|---|
| SCR-05 Problems | ![Mobile](screenshots/scr-05-iphone-15.png) | ![Tablet](screenshots/scr-05-ipad.png) | ![Desktop](screenshots/scr-05-desktop-1440.png) |
| SCR-06 Problem details | ![Mobile](screenshots/scr-06-iphone-15.png) | ![Tablet](screenshots/scr-06-ipad.png) | ![Desktop](screenshots/scr-06-desktop-1440.png) |

*Figure 1. The three design variants in the application (Light). SCR-05 images are the approved visual snapshots
(made on Linux); SCR-06 images are from the same tests.*

| Watch (198 px) | Pixel 7 landscape (863 px) | Galaxy Z Fold 6 unfolded (928 px) |
|---|---|---|
| ![Watch](screenshots/scr-06-watch.png) | ![Landscape](screenshots/scr-06-pixel-7-landscape.png) | ![Foldable](screenshots/scr-06-galaxy-fold.png) |

![Ultrawide](screenshots/scr-06-ultrawide.png)

*Figure 2. Special classes: watch status view; landscape phone on the rail; foldable with list and details on the two
halves; ultrawide 3440 x 1440 with three panes (list, details, suggestions) inside the 1760 px content width. A 4K
screen looks like the desktop with the content limited and centred ([screenshot](screenshots/scr-06-4k.png)).*

How blocks reflow:
- **Tables** (Problems, and any table with `stack`) become rows of label and value pairs when their container is
  narrower than 37.5 rem; the sort buttons stay as a bar above the rows. Other data tables and code blocks scroll
  sideways in their own frame (allowed by WCAG 1.4.10).
- **Two-column pages** (SCR-07 Verify, SCR-09 result with its summary column, Project settings) use a container
  query on `<main>`: one column below 52 rem of content width, whatever the screen.
- **Filter bar, display settings footer, suggestion cards**: container queries on their own width.
- **Dialogs** become bottom sheets on phones with the actions in a sticky footer.
- **Type and spacing**: rem everywhere, `clamp()` for the page title, section titles and page padding; pixels only
  for 1 px borders.

## Navigation patterns
| Class | Pattern | Rules |
|---|---|---|
| Phone | Top bar (project switcher, account menu) and **bottom tab bar** | Problems, Suggestions, Verifications, Settings, and Admin only for the Administrator; the active tab has a bar and `aria-current`; with five tabs under 360 px only the active tab shows its label (all keep their names) |
| Tablet | **Side rail** with icons | "Expand menu" shows the labels; the choice is kept on the device; labels are accessible names and tooltips |
| Desktop and larger | **Full sidebar** | As specified in 3.2 |
| Watch | **Icon row** under the top bar | Read-only: forms and primary actions are hidden, message I-11 "Status only. Open on a larger screen to act." |

The five destinations and their names are the same on every class (spec 3.2), and Administration appears only for
the Administrator role on every class (spec 3.3; tested on all 11 device projects).

One-hand use on phones: the main actions of a form (Start verification, Accept and Reject) sit in a **sticky action
bar** in the bottom third, above the tab bar; while the on-screen keyboard is open the tab bar is hidden and the bar
rises with the keyboard.

## Detection: `useDevice`
[`qopt-web/src/shared/lib/device/`](../../qopt-web/src/shared/lib/device/): one hook reads the window size,
`devicePixelRatio` and the media features `pointer`, `hover`, `prefers-color-scheme`, `prefers-reduced-motion`,
`prefers-contrast` and `horizontal-viewport-segments`, and returns the width class, orientation, aspect ratio,
ultrawide and foldable flags, touch, the navigation pattern and the number of panes. The rules are a pure function
(`describeDevice`, 25 unit tests); the hook subscribes to `resize`, `orientationchange` and every media query, so the
shell rebuilds its navigation and the Problems page its panes as soon as the window changes class. CSS keeps using
media and container queries for the look; the hook decides what is rendered.

Keyboard: [`shared/lib/keyboard`](../../qopt-web/src/shared/lib/keyboard/keyboard-inset.ts) watches the VisualViewport
API, writes the covered height to `--keyboard-inset`, marks `html[data-keyboard-open]` and scrolls the focused field
into view; the meta viewport sets `interactive-widget=resizes-content` (browsers that resize the layout need nothing
else) and `viewport-fit=cover` with safe-area insets on all bars for notches and the home indicator.

## Theme and display settings
- Light (direction A, accent #3554F0) and Dark (direction B, accent #5CC8FF) from the tokens; **System** follows
  `prefers-color-scheme` by default.
- **SCR-16 Display settings** (`/settings/display`, account menu > Display settings): Text size 90-150 % in steps of
  10, Theme (System, Light, Dark), Density (Comfortable, Compact), Motion (System, Reduce motion). Every change applies
  at once and is saved in local storage (`qopt.display`); a script in `index.html` applies it before the first paint.
  Text size scales the root font size, so all rem values (text and layout) follow. Store:
  [`shared/lib/display`](../../qopt-web/src/shared/lib/display/display-store.ts); form:
  [`features/display-settings`](../../qopt-web/src/features/display-settings/ui/DisplaySettingsForm.tsx).
- Images: icons are one SVG sprite; the sign-in page shows a product picture with `srcset` (480, 960, 1440 px WebP,
  Light or Dark) and `sizes`, intrinsic `width`/`height`, `aspect-ratio` and `object-fit`, loaded lazily.

## Tests
```bash
cd qopt-web
npm run test                 # unit tests, among them useDevice, display settings, keyboard, breakpoints
npm run build:demo
npm run test:adaptive        # all device projects: layout, targets, axe, zoom, visual snapshots (Linux)
npx playwright test --project=iphone-se   # one device
npm run test:visual:update   # new reference images, made in the Playwright Linux container (Docker)
```

| What | Where | Devices |
|---|---|---|
| Navigation pattern, five destinations, Administration only for the Administrator, 1/2/3 panes | `e2e/adaptive/layout.spec.ts` | all 11 |
| No sideways overflow, no overlapping or clipped text and controls, targets at least 44 px on touch, last content not under the tab bar | `e2e/adaptive/layout.spec.ts`, checker `e2e/adaptive/checks.ts` | all 11, 7 key screens |
| Sticky action bar above the tab bar and in the bottom half | `e2e/adaptive/layout.spec.ts` | phones |
| WCAG 2.2 AA with axe (contrast included) in Light and Dark | `e2e/adaptive/accessibility.spec.ts` | Mobile, Tablet, Desktop variants |
| 200 % zoom and 400 % reflow (320 CSS px): nothing lost, navigation and main action reachable | `e2e/adaptive/zoom.spec.ts` | desktop |
| Visual snapshots of 7 key screens in Light and Dark (42 images) | `e2e/adaptive/visual.spec.ts`, `e2e/__screenshots__/` | Mobile, Tablet, Desktop |
| `useDevice`, display settings, keyboard inset, shared breakpoints, tab bar and rail | Vitest (`src/**/*.test.ts(x)`) | jsdom |

Device projects (`playwright.config.ts`): watch 198 x 242, iPhone SE, iPhone 15, Pixel 7 portrait and landscape,
iPad Pro 11 portrait and landscape, Galaxy Z Fold 6 (unfolded), desktop 1440 x 900, 4K 3840 x 2160, ultrawide
3440 x 1440. CI runs them in the web job ("Adaptive UI on 11 emulated devices").

Results on 2026-11-24 (local, macOS): 424 unit tests and 193 Playwright tests passed (27 earlier end-to-end tests
plus 166 adaptive tests; the 42 visual snapshots ran and passed in the Linux container); two full runs in a row
without a failure. The checker found and the build fixed: targets under 44 px (search field, breadcrumbs, tabs,
segments, sort buttons, row links, rail logo, a copy button squeezed to 18 px), a tab name that did not contain its
visible label "Admin" (WCAG 2.5.3), and text running out of the screen on the watch (search field, chips, metric
rows).

Re-checked on 2026-11-25 before merge: the full Playwright suite in the Linux container (as CI runs it) found the
"Copy application.properties" button pushing the watch connection screen to 204 px, which macOS fonts had hidden;
the code card's file name now wraps. The watch also got tests that the five sections stay in one row and that
"Create new key" is hidden. Results: 424 unit tests; 195 Playwright tests on macOS; all 237 (with the 42 visual
snapshots) in the Linux container.

## Where each requirement is met
| Requirement | Level | Figma (file UJrrlZOtzOHSes5kJs2CeV) | Code |
|---|---|---|---|
| Layouts for mobile, tablet and desktop of the key screens | Minimum | Page 08: SCR-05 (172:16, 172:197, 172:384), SCR-06 (174:1456, 174:1653, 174:1810), SCR-09 result (175:1960, 175:2302, 175:2567), SCR-09 decision (176:3044, 176:3344, 176:3565), SCR-04 connection (176:3702, 176:4006, 176:4150) | `widgets/app-shell/*`, `pages/problems/*`, container queries in the page modules |
| Responsive grid, nothing overlaps | Minimum | Grid styles grid/mobile, grid/tablet, grid/desktop on every frame; Layout modes | `shared/styles/breakpoints.css`, `layout.spec.ts` overlap check |
| Navigation per class, main navigation always visible | Minimum | Bottom tab bar, Side rail, Top app bar on page 09; every frame on page 08 | `BottomTabBar.tsx`, `Sidebar.tsx` (rail), `TopBar.tsx`, `nav-items.ts` |
| Touch targets 44 px | Minimum | Button, Icon button, Tab bar item, Rail item with Size=Mobile/Tablet (44 px) on page 09 | `tokens.css` (`--touch`), component modules; target check |
| Breakpoints shared by design and code | Maximum | Variable collections "Breakpoint" (161:17709) and "Layout" (161:17720), board 162:5 | `config/breakpoints.json`, `styles/breakpoints.css`, `breakpoints.test.ts` |
| Landscape, 4K, ultrawide, foldable, watch | Maximum | SCR-05 and SCR-09 landscape (172:490, 172:612, 175:2674, 175:2777); 4K 179:4102, ultrawide 179:4374, foldable 179:4635, watch 179:4903 | `describe-device.ts`, `ProblemsPage.module.css` (`data-panes`, `data-fold`), `AppShell.module.css` |
| Automatic detection | Maximum | Annotations on page 08 | `shared/lib/device/use-device.ts` |
| One-hand use, keyboard safety | Maximum | SCR-03 keyboard open (178:3832), Sticky action bar (page 09), bottom sheet SCR-09 decision 176:3044 | `ActionBar.tsx`, `Dialog.module.css`, `shared/lib/keyboard`, meta viewport in `index.html` |
| Components with sizes and all states | Maximum | Page 09: Button (54 variants), Icon button (18), Text field (12), Tab bar item, Bottom tab bar, Rail item, Side rail, Problem row card | `shared/ui/*` |
| Light and Dark, display settings | Maximum | Dark: 172:690, 172:812, 175:2884, 175:2993, 178:4067; SCR-16 178:3942, 178:4191 | `shared/lib/display`, `features/display-settings`, `pages/display-settings`, `tokens.css` |
| Contrast at least 4.5:1 in both themes | Maximum | Measured on all 1,252 texts of page 08: lowest 4.99:1 Light, 5.89:1 Dark | axe in `e2e/adaptive/accessibility.spec.ts` (Light and Dark) |
| Relative units, fluid type | Maximum | - | every `*.module.css` (rem), `clamp()` in `tokens.css` |
| Responsive images, SVG icons | Maximum | Icons as vector components on page 09 | `public/icons/sprite.svg`, `pages/sign-in/ProductPreview.tsx` |
| 200 % zoom and reflow, safe areas | Maximum | - | `e2e/adaptive/zoom.spec.ts`, `env(safe-area-inset-*)` in the bars |
| Tests on devices, in CI | Maximum | - | `playwright.config.ts`, `e2e/adaptive/`, `.github/workflows/ci.yml` |
| Known Figma issues fixed | - | ERR-10 27:3854 (no clipping), SCR-05 22:262 and 54:11932 (cut card), chart components 28:1151 and 28:1152 | - |

## Limitations
- Every device project runs in Chromium with the device's viewport, pixel ratio, touch and user agent; Safari
  (WebKit) on iOS and real devices were not tested. The on-screen keyboard cannot be emulated in Playwright: the
  inset logic has unit tests, the bars were checked by layout tests only.
- Browser zoom is tested as the viewport and pixel ratio the page gets at 200 % and 400 % (Playwright cannot press
  Ctrl and +).
- Foldables are recognised by the viewport segments API (Chromium on dual-screen devices) or, elsewhere, by a tablet
  width with a nearly square window; a tablet window of that shape also gets two panes.
- Stacked table rows use `display: block` on table elements; some browsers then stop announcing them as a table.
- The Figma phone frame of SCR-05 groups the filters behind a "Filters" button; the application shows the filter bar
  itself, wrapped over two lines.
- The muted text on a selected row at 4.47:1 was not found in Figma (all texts there are at least 4.5:1); in the
  application axe reports no contrast failure on SCR-05 with a selected row in either theme.
- The watch section icons of the Administrator are 36 to 39 px wide (44 px high), below the 44 px rule but above
  the 24 px minimum of WCAG 2.5.8; the target check allows this for the icon row only.
- Visual snapshots compare on Linux only; on macOS and Windows they are skipped unless `VISUAL=1`.
