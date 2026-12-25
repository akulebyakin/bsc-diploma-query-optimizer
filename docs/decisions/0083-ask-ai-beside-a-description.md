# ADR 0083: "Ask AI" opens the assistant beside a description

- Status: accepted (owner approved the mockups, project thread 2026-12-25)
- Date: 2026-12-25
- Extends ADR 0051 (entry points) and ADR 0055 (the assistant's colours)

## Context
The new pages (problem types, problem details) describe a problem and offer the assistant next to it. An assistant that
is always open takes a third of the window, also from people who do not use it.

## Decision
| Part | Choice |
|---|---|
| Closed | one pill, **Ask AI**, with the sparkle icon and a violet gradient that shines |
| Motion | endless, 6 s per pass, faster under the pointer; exception to D22 on the owner's request; off with "reduce motion" |
| Open, wide window | `AssistantPanel layout="side"`: a column in the page, not a dialog; only the conversation scrolls |
| Open, phone | the same panel as a sheet at the bottom (`sheet`), or in place of the content |
| Panel | ready questions as chips above a one-row field; dictation, rating, history and new conversation are icon buttons |
| Safety | every answer keeps "Generated, not tested"; the warning about statements that change data stays |

## Consequences
- Pages place the panel and return focus to the button; the panel itself has one implementation.
- WCAG 2.2.2 asks for a way to stop motion longer than 5 s: the way is the system's "reduce motion" setting.
