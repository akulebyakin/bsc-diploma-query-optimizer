# Empty message

- Case: `incorrect-01-empty` (incorrect)
- Captured: 2026-12-16T18:14:46.059Z from https://qopt.kulebiakin.com through the browser session of the SPA (cookie and CSRF token)
- Raw: [`raw/incorrect-01-empty.json`](raw/incorrect-01-empty.json)

## POST /api/v1/projects/1/assistant/conversations → 201 (105 ms at the client)

Request:

```json
{}
```

Response:

```json
{
  "id": "85fffdc9-98c7-4d79-a69f-68403b438c88",
  "projectId": 1,
  "problemId": null,
  "createdAt": "2026-12-16T18:14:38.362597376Z",
  "expiresAt": "2026-12-17T18:14:38.364466730Z",
  "messages": []
}
```

## POST /api/v1/assistant/conversations/85fffdc9-98c7-4d79-a69f-68403b438c88/messages → 422 (109 ms at the client)

Request:

```json
{
  "text": "   "
}
```

Response:

```json
{
  "instance": "/api/v1/assistant/conversations/85fffdc9-98c7-4d79-a69f-68403b438c88/messages",
  "status": 422,
  "title": "Unprocessable Content",
  "code": "VALIDATION_FAILED",
  "reference": "DCB6-3724",
  "fieldErrors": [
    {
      "field": "text",
      "code": "REQUIRED"
    }
  ]
}
```

