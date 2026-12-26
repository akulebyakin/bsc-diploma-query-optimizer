# Fix plan

Approved by the owner on 2026-12-26; built as SCR-19 and SCR-20 (ADR 0091, ADR 0092). Live copy of the mockup:
[canvas](https://claude.ai/artifact/9QbTuG6TT48EQNghPj2meU). Numbers in it are samples. `source/` holds its frames
(`*.dc.html`); they open only inside the canvas.

Screens of the built page:

| Add to plan | Test | Change the code | Phone |
|---|---|---|---|
| ![Problem with the button](desktop-problem.png) | ![Plan, first step](desktop-test.png) | ![Text for Claude Code](desktop-code.png) | ![Phone](phone.png) |

| Differs from the mockup | Why |
|---|---|
| "Pull request" shows no code changes before it exists | Claude Code writes them in GitHub Actions; a template could cover indexes and settings only |
| "Create pull request" needs a token instead of an installed GitHub App | works for a platform on localhost too (ADR 0092) |
| No estimated total of all fixes | one verification tests one suggestion; the live check shows the real sum |
