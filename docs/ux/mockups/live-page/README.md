# Live page (SCR-15): mockup and result

Mockup approved by the owner on 2026-12-25, built 1:1 (ADR 0076). Numbers are examples.

| | Mockup | Built page (demo data) |
|---|---|---|
| Desktop | [`Main.dc.html`](mockup/Main.dc.html) | ![Live page](built/desktop.png) |
| Open endpoint | [`Endpoint.dc.html`](mockup/Endpoint.dc.html) | ![Endpoint details beside the list](built/desktop-endpoint.png) |
| Phone | [`Phone.dc.html`](mockup/Phone.dc.html) | ![Live page on a phone](built/phone.png) |
| Before the first request | [`Empty.dc.html`](mockup/Empty.dc.html) | ![Empty Live page](built/empty.png) |

`mockup/gen.js` writes the four files and `canvas.json`; they are drawn by the canvas they were made in
([online](https://claude.ai/artifact/GzWqQYby3uWFWY8a2Z7fUu)), not by a browser alone.

| Differs on purpose | Reason |
|---|---|
| Opening an endpoint on a phone shows it in place of the list | the mockup has no phone frame of it; same pattern as Problems |
| "Not tested" instead of "Not verified"; no colour unless the verdict is "Improves" | wording and rule of the Suggestions page |
| p95 column hidden when the table is narrower than 760 px | no sideways scrolling; the details show p95 |
| Dashed p95 line in the chart (2026-12-27) | an average hides a few slow requests |
| "DB 46 ms" and "Average DB time" | an older collector does not measure the response |
