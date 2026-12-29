# UX design (Stage 3)

UX Design Specification of the platform and its sources. Start with `ux-specification.md`.

| File | Content |
|---|---|
| `ux-specification.md` | The specification: research and personas, navigation scheme, 3 key scenarios, screens with validation and message texts, visual style and component library, exception handling, Figma structure, usability test plan and results template, decision log, traceability, accessibility checklist (WCAG 2.2 AA) |
| `diagrams/*.mmd` | Mermaid sources: `sc1-connect-project`, `sc2-verify-suggestion`, `sc3-decide`, `sitemap`, `page-states`, `status-lifecycle` |
| `diagrams/*.png`, `diagrams/*.svg` | Rendered diagrams; regenerate with `diagrams/render.sh` (needs `@mermaid-js/mermaid-cli`) |
| `UX_Design_Specification_Kulebiakin_Andrei.pdf` | The specification as a PDF for the experts (A4, contents with page numbers, captions, Figma figures and links); regenerate with `tools/export_pdf.sh` |
| `adaptive/` | Figma pages 08 Adaptive layouts and 09 Adaptive components as PNGs and a PDF (`adaptive-layouts.pdf`); see [`../adaptive-ui/README.md`](../adaptive-ui/README.md) |
| `tools/export_pdf.sh` | Builds the PDF in one command: `docs/ux/tools/export_pdf.sh` (needs python3 and Google Chrome or Chromium; no network, no other packages). Uses `tools/md2html.py` (Markdown to print HTML) and `tools/pdf_pages.py` (page numbers for the contents) |
| `mockups/live-page/` | First version of the Live page (SCR-15): mockup and screenshots |
| `mockups/live-monitoring/` | The three looks offered for the queries on the Live page (SCR-15), the chosen one and screenshots of the built page |
| `mockups/run-queries/` | Approved mockup of the queries inside a run (SCR-15) and screenshots of the built block |
| `mockups/versions/` | Approved mockup of the Versions page (SCR-21) and a screenshot of the built page |
| `figma.md` | Link to the Figma file "Query Optimizer UX", pages, foundations, components, exports (`figma/*.png`) |
| `mockups/` | Approved mockups of later pages: [problem types](mockups/problem-types/README.md) |
| `accessibility-report.md` | Accessibility checks of `qopt-web` (axe, keyboard, zoom, layout) and the earlier pass |
| `mockups/problem-card/` | Approved mockups of the problem details (ADR 0081): images and sources |
| `usability/session-kit.md` | Usability session kit and results workbook |
| `usability/petclinic-demo-answers.md` | Defects of the demo application of the usability test; not for testers |
| `tools/contrast.py` | Computes the WCAG contrast ratios of the palette (`python3 docs/ux/tools/contrast.py`; exit code 1 if a pair fails) |

How the parts link: scenario step (for example SC2.3) -> navigation node and screen ID (SCR-07) -> message ID (V-08).
The same IDs name the frames of the Figma file "Query Optimizer UX" (section 8 of the specification).

| Assessment item | Where |
|---|---|
| Scenarios with alternative flows and errors | Section 4, `diagrams/sc1..sc3` |
| Visual style and component library | Section 6; Figma pages 01-02 |
| Key screens with errors and validation | Sections 5.2-5.11; Figma page 05 |
| User research and personas | Section 2 |
| Usability testing | Section 9 (plan; results to be filled after the sessions) |
| Navigation scheme | Section 3, `diagrams/sitemap` |
| Interactive prototype | Section 8; Figma page 06 |
| Accessibility checklist | Section 12 |

Status: specification ready; section 9.7 is filled from the session workbook after the usability sessions.
