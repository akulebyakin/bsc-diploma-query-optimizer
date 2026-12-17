# Message of 5000 characters

- Case: `incorrect-02-5000-characters` (incorrect)
- Captured: 2026-12-16T18:14:54.041Z from https://qopt.kulebiakin.com through the browser session of the SPA (cookie and CSRF token)
- Raw: [`raw/incorrect-02-5000-characters.json`](raw/incorrect-02-5000-characters.json)

## POST /api/v1/projects/1/assistant/conversations → 201 (107 ms at the client)

Request:

```json
{}
```

Response:

```json
{
  "id": "4e516fe5-b4c2-4bf5-93aa-1b88e247df49",
  "projectId": 1,
  "problemId": null,
  "createdAt": "2026-12-16T18:14:46.211105654Z",
  "expiresAt": "2026-12-17T18:14:46.213555980Z",
  "messages": []
}
```

## POST /api/v1/assistant/conversations/4e516fe5-b4c2-4bf5-93aa-1b88e247df49/messages → 422 (92 ms at the client)

Request:

```json
{
  "text": "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx… (5000 characters)"
}
```

Response:

```json
{
  "instance": "/api/v1/assistant/conversations/4e516fe5-b4c2-4bf5-93aa-1b88e247df49/messages",
  "status": 422,
  "title": "Unprocessable Content",
  "code": "VALIDATION_FAILED",
  "reference": "0411-7DBF",
  "fieldErrors": [
    {
      "field": "text",
      "code": "TOO_LONG"
    }
  ]
}
```

