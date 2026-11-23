# Visual style directions (issue #79)

Outcome: the owner chose **A for Light** and **B for Dark** (decision D20). Fonts are Geist and Geist Mono in both modes. The page `00 Directions` and the extra modes were removed after the choice; these images are the record.

Figma page `00 Directions` in "Query Optimizer UX" shows SCR-06 Problem details and SCR-09 Verification result (Improves) in three directions. The screens are the page 05 frames rendered with extra variable modes (`Color`, `Radius`, `Typography`: Direction A, B, C), so structure, texts and states are unchanged; the default mode of every collection is still the current style.

| Direction | Idea | Fonts | Accent |
|---|---|---|---|
| A Cool light | Light, cool neutral greys, one vivid blue for primary actions, links and focus | Geist, Geist Mono | `#3554F0` |
| B Night | Dark first, high contrast, sky-blue accent with dark text on primary buttons | Inter, JetBrains Mono | `#5CC8FF` |
| C Ink | Monochrome; black ink for primary actions and focus, colour only for status | IBM Plex Sans, IBM Plex Mono | `#111111` |

`tokens.json` holds the three token sets and the contrast ratio of every pair (the 27 pairs of `docs/ux/tools/contrast.py`, same formula); all pairs pass WCAG 2.2 AA. Status keeps icon + text in every direction.

