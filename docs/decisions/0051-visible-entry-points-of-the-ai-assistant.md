# ADR 0051: Visible entry points of the AI assistant

- Status: accepted (the owner chose variant B of the mockups on 2026-12-17); the Problems banner is replaced by a
  pill in the filter row (ADR 0061)
- Date: 2026-12-17
- Amends ADR 0046 (query tuning assistant) for the SPA only; the API and the server are unchanged.

## Context
The owner found the assistant invisible. In the detail pane of SCR-05 it was a grey lightbulb icon without a label in
the pane's header row, and the same lightbulb marks **Suggestions** in the navigation, so it read as "suggestions",
not as an AI assistant. A user saw it only after opening a problem and finding the icon. The mockups of three
variants (accent in place, hint on the page, launcher on every page) were reviewed by the owner.

## Options
| Criterion | A. "Ask AI" accent in the pane header | B. Hint on the Problems page and a large button in the problem | C. Launcher on every page and a side panel |
|---|---|---|---|
| Seen before a problem is opened | no | yes (hint) | yes |
| Says what the assistant is for | a one-time tooltip | yes: hint text and three offered questions | yes |
| API change | none | none | a conversation without a problem everywhere, context switching |
| Effort before the expert review | small | small to medium | large |

## Decision
Option B.
- **Icon:** `sparkles` (Lucide), not the lightbulb, which stays the icon of suggestions.
- **Hint on SCR-05:** "AI assistant is on for this project" with one line on what it does and that answers are not
  tested, a button "Explain the top problem" (opens the first problem of the list with the chat started) and "Hide
  this hint", remembered in the browser (`localStorage` key `qopt.assistantHint.hidden`, not personal data).
- **In the problem (pane and full page):** a large button "Explain with AI assistant" under the title, and three
  offered questions ("Why is it slow?", "How do I fix it?", "Where is it in the code?") sent as typed text.
  *Amended by ADR 0104: they are prompt templates.*
- **Where the chat opens:** in the detail pane it replaces the problem details ("Back to the problem" returns, focus
  goes back to the title), and the pane widens to at most 36rem while it is open. On the full page and on phones it
  stays the dialog of ADR 0046.
- **Look and motion:** a gradient of three text colours of the palette (`--color-action-primary`,
  `--color-type-nplusone-text`, `--color-type-fullscan-text`), so contrast and Dark follow the checked tokens. The
  gradient flows three times (4 s each) and stops; hover on a button plays it again; with Reduce Motion it does not
  move. This is a deliberate exception to D22 (short functional motion): it runs once per page view and never on
  numbers or charts.
  *Amended by ADR 0055: the assistant now has its own colours, the same in Light and Dark.*
- Everything is shown only when the assistant is available (role may ask it, `GET /assistant` answers 200, or the
  static demo), as before.

## Consequences
- The assistant is visible on the first screen after sign-in, without changing the server.
- The hint, button and questions add text to SCR-05 and SCR-06; the hint can be hidden.
- The nightly visual snapshots of SCR-05 and SCR-06 (`e2e/adaptive/visual.spec.ts`) change and must be renewed with
  `npm run test:visual:update`.
- Not done (ideas for after the review, shown as "later" in the mockups): open the place in code in the repository,
  a patch ready to copy, starting a verification from the chat, and option C. The assistant stays read-only.
