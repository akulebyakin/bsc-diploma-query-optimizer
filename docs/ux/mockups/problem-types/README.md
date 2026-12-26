# Mockup: Problem types

Approved by the owner on 2026-12-25; built as SCR-18 (ADR 0084, ADR 0083). Live copy:
[canvas](https://claude.ai/artifact/APcFCAxkbrDaPVEFna8AAE). Numbers and answers in it are samples.

| Closed | "Ask AI" pressed | A new check |
|---|---|---|
| ![List and description](desktop.png) | ![The assistant as the third column](desktop-assistant.png) | ![A new check with the mark New](desktop-new-check.png) |

| Phone: list, description, assistant | Dark |
|---|---|
| ![Three phone screens](phone.png) | ![Dark theme](dark.png) |

`source/` holds the frames of the canvas (`*.dc.html`); they open only inside it.

| Differs from the mockup | Why |
|---|---|
| The assistant's header also has History and New conversation, an answer has a rating | parts of the shared panel (ADR 0083) |
| The assistant is a sheet also on windows under 1240 px | three columns do not fit there |
