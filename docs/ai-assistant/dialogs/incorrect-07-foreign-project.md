# Conversation about a project the user cannot see

- Case: `incorrect-07-foreign-project` (incorrect)
- Captured: 2026-12-16T18:15:25.771Z from https://qopt.kulebiakin.com through the browser session of the SPA (cookie and CSRF token)
- Raw: [`raw/incorrect-07-foreign-project.json`](raw/incorrect-07-foreign-project.json)

## POST /api/v1/projects/999999/assistant/conversations → 404 (132 ms at the client)

Request:

```json
{}
```

Response:

```json
{
  "detail": "project 999999 does not exist",
  "instance": "/api/v1/projects/999999/assistant/conversations",
  "status": 404,
  "title": "Not Found",
  "code": "NOT_FOUND",
  "reference": "3E61-06CD"
}
```

