# Explain a full table scan (template)

- Case: `typical-01-explain-full-scan` (typical)
- Captured: 2026-12-16T18:13:33.533Z from https://qopt.kulebiakin.com through the browser session of the SPA (cookie and CSRF token)
- Raw: [`raw/typical-01-explain-full-scan.json`](raw/typical-01-explain-full-scan.json)

## POST /api/v1/projects/1/assistant/conversations → 201 (211 ms at the client)

Request:

```json
{
  "problemId": 1
}
```

Response:

```json
{
  "id": "fa467579-0842-4b1a-97b6-e5e0e5388ce9",
  "projectId": 1,
  "problemId": 1,
  "createdAt": "2026-12-16T18:13:24.117021943Z",
  "expiresAt": "2026-12-17T18:13:24.137322593Z",
  "messages": []
}
```

## POST /api/v1/assistant/conversations/fa467579-0842-4b1a-97b6-e5e0e5388ce9/messages → 200 (2427 ms at the client)

Request:

```json
{
  "template": "EXPLAIN_FULL_SCAN",
  "language": "EN"
}
```

**User** (EN):

> Explain problem 1, a full table scan. Read it with get_problem. Say which table is scanned, how many rows the planner expects to read and to return, and why that is slow for this statement. If the platform proposed no index, explain its reason (noSuggestionReason). If there is a suggestion, say what it changes and what its latest verification says; if it was never verified, say that its effect is not measured yet.

**Assistant** — Generated, not tested; model `gemini-3.5-flash-lite`; tools ['get_problem']; read ['problem:1', 'suggestion:2']; tokens 3044 in / 228 out; 2281 ms on the server; containsSql=True, changesData=False

Problem 1 is a full table scan on the `owners` table (`SELECT o.id,o.first_name,o.last_name FROM owners o WHERE o.last_name LIKE ? ESCAPE ?`) called from `OwnerController.processFindForm()`.

- **Table scanned:** `owners`
- **Rows expected to read:** 100,010
- **Rows expected to return:** 500
- **Why it is slow:** The database has to scan every single row in the large `owners` table to check the `last_name` condition because there is no suitable index for the `LIKE` prefix search.

The platform proposed suggestion 2, which creates a specialized index for prefix searches:
```sql
CREATE INDEX qopt_owners_last_name_idx ON public.owners (last_name text_pattern_ops);
```

Verification 2 measured this change and reported the verdict **IMPROVES** with a speedup ratio of approximately 8.12.

