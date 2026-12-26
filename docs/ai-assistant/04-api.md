# 04. API

The source of truth is the contract [`docs/api/openapi.yaml`](../api/openapi.yaml) (version 0.11.0, tag `assistant`),
with examples in `docs/api/examples/{getAssistant,createConversation,getConversation,sendMessage,sendFeedback}/` and
the entry in [`docs/api/CHANGELOG.md`](../api/CHANGELOG.md). Swagger UI shows the same document (`/swagger-ui`).
This page summarises it.

The examples were captured from qopt-api by `ApiExamplesIT`, with the **scripted test model of `src/test`**, not a
language model. Their summaries say so, and their answer texts start with "Scripted test answer (no language model)".

All operations need a signed-in user (session cookie or a `qopt-scripts` bearer token) and the action `ASK_ASSISTANT`
(every role). **While the assistant is off, every operation answers 404.**

| Operation | Method and path | Success | Errors |
|---|---|---|---|
| `getAssistant` | `GET /api/v1/assistant` | 200 `AssistantInfo` (models, limits, label, `promptVersion`) | 404 off |
| `createConversation` | `POST /api/v1/projects/{projectId}/assistant/conversations`, body `{"problemId": 12}` or `{"problemType": "N_PLUS_ONE"}` (optional) | 201 `AssistantConversation` | 404 unknown project or problem of another project; 503 Redis down |
| `getConversation` | `GET /api/v1/assistant/conversations/{conversationId}` | 200 with the last messages | 404 unknown, expired or someone else's; 422 not a UUID |
| `sendMessage` | `POST /api/v1/assistant/conversations/{conversationId}/messages`, body `{"text": "…"}` or `{"template": "EXPLAIN_FULL_SCAN", "language": "RU"}` or `{"template": "EXPLAIN_SUGGESTION", "suggestionId": 7}` or `{"template": "EXPLAIN_PROBLEM_TYPE"}` or `{"template": "INTERPRET_VERIFICATION", "verificationId": 302}` | 200 `MessageExchange` (`question`, `answer`) | 404; 422 `VALIDATION_FAILED` (text and template both or neither, template without its pinned problem or problem type, suggestion id or verification id) or `ASSISTANT_INPUT_REFUSED`; 429 `ASSISTANT_RATE_LIMITED` / `ASSISTANT_BUDGET_EXCEEDED` with `Retry-After`; 503 `ASSISTANT_UNAVAILABLE` |
| `sendFeedback` | `PUT /api/v1/assistant/conversations/{conversationId}/messages/{messageId}/feedback`, body `{"rating": "UP"}` | 200 the rated `AssistantMessage` | 404 unknown or not an answer |

### Models of the assistant (ADR 0054)
Action `CONFIGURE_ASSISTANT` (ADMINISTRATOR only); these operations answer also while the assistant is off. Examples in
`docs/api/examples/{getAssistantSettings,saveAssistantModel,removeAssistantModel,testAssistantModel}/`. A key is
write-only: no answer contains it; a key saved here is shown by its last four characters (`keyHint`).

| Operation | Method and path | Success | Errors |
|---|---|---|---|
| `getAssistantSettings` | `GET /api/v1/assistant/settings` | 200 `AssistantSettings` (on or off, both models with their source, the providers) | 403 |
| `saveAssistantModel` | `PUT /api/v1/assistant/settings/{slotId}` (`primary` or `fallback`), body `{"provider": "OPENAI", "model": "gpt-4.1-mini", "apiKey": "…"}` | 200 `AssistantSettings` | 422 (`apiKey` required for a new provider, `baseUrl` required for `CUSTOM`); 503 `ASSISTANT_UNAVAILABLE` no encryption secret |
| `removeAssistantModel` | `DELETE /api/v1/assistant/settings/{slotId}` | 200 `AssistantSettings`, the environment decides again | 403 |
| `testAssistantModel` | `POST /api/v1/assistant/settings/{slotId}/test`, same body; empty key = the stored or the environment key | 200 `AssistantModelTestResult` (`ok`, `latencyMs`, `error`, `detail`) | 422 |

## The answer object
```json
{
  "id": "192f990c-…", "role": "ASSISTANT", "language": "RU",
  "text": "…Markdown…",
  "label": "Generated, not tested",
  "sources": {
    "tools": ["get_verification_result", "summarize_plan_change"],
    "refs": ["verification:2", "suggestion:2"],
    "model": "…as the provider reported it…", "fallbackUsed": false,
    "inputTokens": 440, "outputTokens": 70, "latencyMs": 66, "traceId": "32ba3eec…"
  },
  "containsSql": false, "changesData": false, "feedback": "UP"
}
```
(The numbers are from the scripted example `sendMessage/200-two-tools-in-russian.json`, not from a model.)

- `containsSql`: the answer contains SQL. The client says it is advice only and was not run.
- `changesData`: the answer contains a statement that changes data or the schema (other than `CREATE INDEX`). The
  client shows a warning.
- `refs`: the platform objects the tools read, so that the user can open them.

## Problem codes (RFC 9457)
| Code | Status | Extra members | When |
|---|---|---|---|
| `ASSISTANT_INPUT_REFUSED` | 422 | `reason` = `PROMPT_INJECTION` for an injection pattern | empty after normalization, longer than 2000 code points, or an injection pattern (EN/RU) |
| `ASSISTANT_RATE_LIMITED` | 429 | `retryAfterSeconds`, header `Retry-After` | more than `QOPT_ASSISTANT_REQUESTS_PER_MINUTE` messages this minute |
| `ASSISTANT_BUDGET_EXCEEDED` | 429 | `retryAfterSeconds`, header `Retry-After` (to UTC midnight) | the user's tokens of the day are spent |
| `ASSISTANT_UNAVAILABLE` | 503 | - | no model answered (primary, retry, fallback), or Redis is unavailable |

## curl
```bash
curl -s -H "Authorization: Bearer $TOKEN" https://$HOST/api/v1/assistant
```
```bash
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"problemId": 12}' https://$HOST/api/v1/projects/1/assistant/conversations
```
```bash
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"text": "Почему этот запрос медленный?"}' https://$HOST/api/v1/assistant/conversations/$ID/messages
```
