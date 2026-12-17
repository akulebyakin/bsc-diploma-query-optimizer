# ADR 0052: History of assistant conversations in the browser

- Status: accepted (the owner asked for it on 2026-12-17)
- Date: 2026-12-17
- Amends ADR 0046 (query tuning assistant) and ADR 0051 for the SPA only; the API and the server are unchanged.

## Context
The owner found that closing the assistant and opening it again on the same problem always started a new, empty
conversation, although the server keeps every conversation in Redis for 24 hours after its last message (ADR 0046).
He wants to see his earlier conversations, and the same problem's "Explain with AI assistant" should show the earlier
dialog. The API has no operation that lists a user's conversations; adding one changes the contract, the recorded
examples and the role table, and the change had to reach production the same day, before the expert review.

## Options
| Criterion | A. Index of conversation ids in the browser | B. New API operation that lists the user's conversations |
|---|---|---|
| History on another browser or device | no | yes |
| API and contract change | none | new operation, schema, examples, role table |
| Message text stored outside Redis | no (only ids, problem id, a title of at most 80 characters, a time) | no |
| Effort and risk before the review | small | medium |

## Decision
Option A.
- After every answer the SPA remembers the conversation in `localStorage` under
  `qopt.assistant.history.<userId>.<projectId>`: id, pinned problem, the first question as shown in the panel (cut at
  80 characters) and the time of the last answer, newest first, at most 30 entries. No answer text is stored.
- Opening the assistant on a problem reads the newest remembered conversation about that problem with
  `getConversation` and shows its messages; an offered question is asked in it. When the server answers 404 (expired,
  or another user's), the entry is forgotten and a new conversation starts as before.
- The panel has a button "History (N)" next to "New conversation": the list of remembered conversations of the
  project (title, problem, time); choosing one opens it.

## Consequences
- History is per browser and per user; a conversation is still lost 24 hours after its last message.
- Option B stays the way to history on every device; it needs no change of this client except the source of the list.
