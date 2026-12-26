# Versions page (SCR-19): mockup and result

Mockup approved by the owner on 2026-12-26 (ADR 0090). Numbers are examples for Spring PetClinic.

| View | Mockup | State |
|---|---|---|
| Two test runs | ![Two test runs](two-test-runs.png) | built: ![Built page](built-desktop.png) |
| Verified in a test | ![Verified in a test](verified-in-a-test.png) | needs the start of both versions |
| Phone | ![Phone](phone.png) | built, without the parts of the view above |
| Dark | ![Dark](dark.png) | built through the theme's tokens |

`source/` holds the canvas files ([online](https://claude.ai/artifact/FPt1rEohxXeL5g5LMtWrNs)); they are drawn by that
canvas, not by a browser alone.

| Differs on purpose | Reason |
|---|---|
| "Runs" (Tests, In use) on the phone too | without it a phone could not switch the source |
| Six tabs of an administrator show only the active label under 448 px | the labels do not fit |
