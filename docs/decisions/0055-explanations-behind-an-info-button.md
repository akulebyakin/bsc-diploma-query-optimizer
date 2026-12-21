# ADR 0055: Explanations behind an "i" button

- Status: accepted
- Date: 2026-12-21

## Context
The owner found the interface too wordy: a hint under every field, a line under most page titles, notes at the
bottom of cards. Most of these say how something works, which a user needs once, not on every visit.

## Decision
One shared component, `InfoTip` (`qopt-web/src/shared/ui/InfoTip.tsx`): a 24 px "i" button (44 px on touch screens)
that opens a short note on click or tap; a second click, Escape or a click outside closes it.

| Where | Before | Now |
|---|---|---|
| Field and segmented-control hints | line under the control | "i" next to the label; the text stays in `aria-describedby` |
| Page purpose (Projects, Suggestions, Verifications, Display settings) | line under the title | "i" next to the title |
| Card notes (masked key, Live ingest, privacy, slowest endpoints) | paragraph in or under the card | "i" next to the card title |
| I-08 on a decision | line under Accept | "i" next to "Decision"; still the description of the disabled Accept |
| AI assistant banner and panel intro | paragraph | "i" next to the title or the "Generated, not tested" label |

Not moved: verdicts, errors, warnings, empty states, the "production database is not touched" line and data
subtitles (project and period). They are the result or a safety statement, not an explanation.

## Consequences
- Less text on every main screen; the explanation is one click away and screen readers still read field hints.
- The button is named "More information" by default, so a field, card or button keeps a unique accessible name.
- The "i" is hidden in print; the printed report keeps its own notes.
- Figma frames and screenshots in the UX specification still show the old lines until they are renewed.
