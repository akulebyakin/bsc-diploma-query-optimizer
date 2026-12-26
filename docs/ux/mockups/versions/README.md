# Versions page (SCR-21): mockup and result

Mockup approved by the owner on 2026-12-26 (ADR 0090). Numbers are examples for Spring PetClinic.

| View | Mockup | State |
|---|---|---|
| Two test runs | ![Two test runs](two-test-runs.png) | built: ![Built page](built-desktop.png) |
| Verified in a test | ![Verified in a test](verified-in-a-test.png) | built (ADR 0093): ![Built page](built-verified.png) |
| Phone | ![Phone](phone.png) | built |
| Dark | ![Dark](dark.png) | built through the theme's tokens |

`source/` holds the canvas files ([online](https://claude.ai/artifact/FPt1rEohxXeL5g5LMtWrNs)); they are drawn by that
canvas, not by a browser alone.

| Differs on purpose | Reason |
|---|---|
| "Runs" (Tests, In use) on the phone too | without it a phone could not switch the source |
| On a phone only the active tab shows its label | six tabs since the page Fix plan; the labels do not fit |
| No button "Run a test" | the platform starts no containers (ADR 0093); a test runs on a developer's machine or in CI |
| Name of the scenario and "Changed queries" on demand | one request can have several scenarios; the queries explain the verdict |
| Day of the test in "Runs" | an old test is easy to take for a new one |
