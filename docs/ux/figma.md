# Figma file "Query Optimizer UX"

Link: https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV (in the owner's Figma team; sharing settings unchanged).
The file `Vimh7iafmGz68qtNv89SKx` (BA-block mockups, Appendix B.5) is not changed.

Built from `ux-specification.md` section 6 in the Workbench direction (decision D19, PR #69).

## Pages
| Page | Content | Status |
|---|---|---|
| 00 Cover and index | Title, how to read, legend of IDs, links to every page and to the specification | done (#55) |
| 01 Foundations | Colour variables with descriptions, contrast board (27 pairs), text styles, grid style and the three layouts, spacing, radius, shadow | done (#55) |
| 02 Components | Every component of 6.5 with variants, states, description and a rule annotation; Lucide icon set | done (#55) |
| 03 Scenarios | SC1-SC3 flows linked to screen frames | #56 |
| 04 Navigation | Sitemap with roles and states | #56 |
| 05 Screens | SCR-01 to SCR-14 with all states | #56 |
| 06 Prototype | Clickable flows SC1 Connect, SC2 Verify, SC3 Decide | #57 |
| 07 Accessibility | Focus order, landmarks, headings, target sizes, checklist | #63 |

## Foundations
- **Variables.** Collection `Color` (mode Light, 29 variables), `Spacing` (4, 8, 12, 16, 24, 32, 48), `Radius` (control 4, card 6, chip 999), `Size` (button heights 32 and 40, icon 16 and 20, sidebar 200, detail pane 368, summary column 340, minimum target 24). Every variable has an explicit scope and the web code syntax `var(--color-text-primary)`.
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

## Exports
- `figma/foundations.png`: page 01 at 1x (1440 x 3527 px).
- `figma/components.png`: page 02 at 1x (6396 x 5465 px). The issue asks for 2x; 2x of page 02 would be about 12,600 px wide, so 1x is committed. Open the Figma file for detail.

## Known limitations
- Icons are drawn from the Lucide outlines at 16 px; the product uses the SVG files of the Lucide package directly (#59).
- Tabular figures: Figma text styles cannot switch on OpenType features through the plugin interface; the product sets `font-variant-numeric: tabular-nums` in CSS.
- Spec inconsistency: the suggestion kinds are "Add index", "Fix repeated queries", "Rewrite query" in the glossary (section 1) but "ORM change" and "Query change" on SCR-06 and SCR-07. The Chip uses the screen labels plus "Add index"; to be settled with the owner (comment on #55).
