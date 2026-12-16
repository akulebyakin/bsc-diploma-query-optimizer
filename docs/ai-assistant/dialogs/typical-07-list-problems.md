# Overview of the open problems

- Case: `typical-07-list-problems` (typical)
- Captured: 2026-12-16T18:14:38.216Z from https://qopt.kulebiakin.com through the browser session of the SPA (cookie and CSRF token)
- Raw: [`raw/typical-07-list-problems.json`](raw/typical-07-list-problems.json)

## POST /api/v1/projects/1/assistant/conversations → 201 (102 ms at the client)

Request:

```json
{}
```

Response:

```json
{
  "id": "c64d7607-766a-46c6-b5dc-cd01615e26c2",
  "projectId": 1,
  "problemId": null,
  "createdAt": "2026-12-16T18:14:29.225951449Z",
  "expiresAt": "2026-12-17T18:14:29.227454817Z",
  "messages": []
}
```

## POST /api/v1/assistant/conversations/c64d7607-766a-46c6-b5dc-cd01615e26c2/messages → 200 (1266 ms at the client)

Request:

```json
{
  "text": "Which open problems of this project should I fix first?"
}
```

**User** (EN):

> Which open problems of this project should I fix first?

**Assistant** — Generated, not tested; model `gemini-3.5-flash-lite`; tools ['list_problems']; read ['problem:3', 'problem:1']; tokens 2748 in / 155 out; 1172 ms on the server; containsSql=False, changesData=False

You should fix **problem 3** first. 

It is an N+1 query problem ("Repeated queries on visits") in `OwnerController.showOwner()` (`GET /owners/{ownerId}`) that accounts for 89.1% of the endpoint's time across 360 calls. 

**Problem 1** (full table scan of owners in `OwnerController.processFindForm()`, `GET /owners`) is also open and takes more total duration (385.0 ms vs 79.2 ms), but problem 3 has a much larger share of its endpoint's time and is typically easier to fix via ORM fetching or batching.

