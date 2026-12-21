# ADR 0055: Fixed colours of the AI assistant in Light and Dark

- Status: accepted (asked for by the owner on 2026-12-21)
- Date: 2026-12-21
- Amends ADR 0051 (visible entry points of the AI assistant): the gradient no longer follows the theme.

## Context
ADR 0051 built the assistant's gradient from three text colours of the palette (`--color-action-primary`,
`--color-type-nplusone-text`, `--color-type-fullscan-text`). In Dark these tokens are pastel (light blue, lavender,
cyan) with dark text on them, so the assistant's banner, badge and buttons lost the saturated blue-violet-teal look
they have in Light. The owner asked that the assistant keep its AI style in the dark theme.

## Decision
- New tokens in `tokens.css`: `--color-ai-1..3` (`#3554f0`, `#6526b8`, `#0b5a80`, the Light values) and
  `--color-text-on-ai` (`#ffffff`). They are the same in both themes and are used for every filled or bordered
  surface of the assistant: the "Explain" buttons, the badge, the border of the banner and of the prompt chips.
  White text on each stop passes 4.5:1 (5.7, 8.3, 7.5).
- The gradient used as text (the words "AI assistant") and the label of the prompt chips sit on the page surface, where
  the deep stops fall to about 2:1 in Dark. For them `--color-ai-text-1..3` equal the fixed colours in Light and take
  brighter shades of the same hues in Dark (`#6585ff`, `#9b6bff`, `#2aa3d6`; at least 4.6:1 on `--color-bg-surface`
  and `--color-bg-subtle`).
- The palette tokens of ADR 0051 are unchanged; only the assistant stops reading them.

## Consequences
- The assistant looks the same in Light and Dark and stands apart from the rest of the Dark palette, which is the point.
- Text contrast in Dark stays at WCAG AA; the gradient text is not pixel-identical to Light.
