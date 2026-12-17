# Explain a full table scan (template)

- Case: `typical-01-explain-full-scan` (typical)
- Captured: 2026-12-17T11:01:48.210Z from https://qopt.kulebiakin.com through the browser session of the SPA (cookie and CSRF token)
- Raw: [`raw/typical-01-explain-full-scan.json`](raw/typical-01-explain-full-scan.json)

## POST /api/v1/projects/1/assistant/conversations → 201 (337 ms at the client)

Request:

```json
{
  "problemId": 1
}
```

Response:

```json
{
  "id": "43efbcef-5eb3-4081-b34f-0666e4299bfc",
  "projectId": 1,
  "problemId": 1,
  "createdAt": "2026-12-17T11:01:34.639839339Z",
  "expiresAt": "2026-12-18T11:01:34.667719914Z",
  "messages": []
}
```

## POST /api/v1/assistant/conversations/43efbcef-5eb3-4081-b34f-0666e4299bfc/messages → 200 (6556 ms at the client)

Request:

```json
{
  "template": "EXPLAIN_FULL_SCAN",
  "language": "EN"
}
```

**User** (EN):

> Explain problem 1, a full table scan. Read it with get_problem. Say which table is scanned, how many rows the planner expects to read and to return, and why that is slow for this statement. If the platform proposed no index, explain its reason (noSuggestionReason). If there is a suggestion, say what it changes and what its latest verification says; if it was never verified, say that its effect is not measured yet.

**Assistant** — Generated, not tested; model `gpt-4.1-mini-2025-04-14` (fallback); tools ['get_problem']; read ['problem:1', 'suggestion:2']; tokens 3447 in / 174 out; 6380 ms on the server; containsSql=True, changesData=False

Problem 1 is a full table scan of the "owners" table. The planner expects to read about 100,010 rows and return around 500 rows matching the filter on last_name with a prefix search (last_name like 'a%'). This is slow because it scans the entire table instead of using an index, which is costly given the large table size.

The platform proposed creating an index on the last_name column using text_pattern_ops for prefix search:

```sql
CREATE INDEX qopt_owners_last_name_idx ON public.owners (last_name text_pattern_ops)
```

This index change was accepted and verified, showing an improvement with a speedup factor of about 8.12. So the fix significantly speeds up this query by enabling index access for the prefix search.

