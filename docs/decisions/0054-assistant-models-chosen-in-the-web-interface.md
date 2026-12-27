# ADR 0054: Models of the assistant chosen in the web interface

- Status: accepted (asked for by the owner on 2026-12-17)
- Amended by: ADR 0096 (Claude through the Messages API)
- Date: 2026-12-17
- Amends ADR 0046 (query tuning assistant): the provider, model and key of the chat may come from the database as
  well as from the environment.

## Context
The chat assistant of ADR 0046 reads its two models (primary and fallback) from environment variables of qopt-api.
In production they are variables of the Coolify application, so changing a model or a key means editing Coolify and
redeploying, about three minutes without service, and every deployment signs all users out. The owner asked to pick
the provider, the model and the key in the application itself and have it work without visiting Coolify.

Constraints: keys are secrets and must never be returned by the API or written to logs; the read-only database role
`app_read` must not read them (`docs/database/security.md`); the change must not need a new secret in Coolify, or the
point of the feature is lost; the environment configuration must keep working for local runs and the tests.

## Options
| Criterion | A. Keep the environment only | B. Settings table, key encrypted with a secret the server already has | C. Settings table, key in plain text | D. External secret store (Vault, cloud KMS) |
|---|---|---|---|---|
| Change without Coolify and restart | no | yes | yes | yes |
| Key readable from a database dump or by `app_read` | n/a | no (encrypted, column not granted) | yes | no |
| New infrastructure | none | none | none | a new service and its credentials |
| Effort | none | medium | small | large |

## Decision
Option B.
- **Table** `assistant_model_setting` (migration V25): one row per slot (`PRIMARY`, `FALLBACK`) with provider,
  base URL, model, encrypted key and its last four characters, `reasoning_effort`, prices, who changed it and when.
  `app_read` may select every column except the key and its hint; only `svc_api` writes.
- **Encryption:** AES-256-GCM, a fresh 12-byte nonce per key, with a key derived by HKDF-SHA256 from
  `QOPT_ASSISTANT_SETTINGS_SECRET` or, when that is empty, from the client secret of qopt-api, which production
  already has. A secret shorter than 16 characters is refused: keys cannot be saved, the rest works.
- **Precedence per slot:** a saved row replaces the environment variables of that slot; "Remove" goes back to them.
  A saved primary switches the chat on even while `QOPT_ASSISTANT_CHAT_ENABLED=false`. Timeouts and output limits
  stay those of the environment.
- **No restart:** qopt-api reads the two rows before each message (two primary-key reads) and rebuilds its model
  clients only when a row's `updated_at` changed. If the read fails, the last models stay in use.
- **Providers:** OpenAI, Google Gemini, Anthropic Claude and OpenRouter with their OpenAI-compatible base URLs, and
  "another OpenAI-compatible server" with an address of the administrator's choice. No new client code: all of them
  speak the Chat Completions protocol the assistant already uses.
- **API** (ADMINISTRATOR only, new action `CONFIGURE_ASSISTANT`): `GET /assistant/settings`,
  `PUT` and `DELETE /assistant/settings/{slotId}`, `POST /assistant/settings/{slotId}/test` (one request without tools).
  A key is write-only: the answer shows whether a key is set and, for a saved key, its last four characters. An empty
  key on save keeps the stored key while the provider and the base URL are the same.
- **SPA:** Administration > Assistant, one card per model with "Test connection", "Save" and "Remove".

## Consequences
- A model or a key changes in seconds and takes effect from the next message, without Coolify or a deployment.
- Two sources of truth: what is in Coolify may no longer be what runs. The page and `GET /assistant/settings` show
  the source of each model ("Set here", "From the deployment").
- Rotating the server secret makes stored keys unreadable; the page reports it and the key has to be entered again.
  Whoever holds both a database dump and the secret can decrypt the keys.
- "Test connection" lets an administrator make qopt-api send a request to any address (a server-side request on
  demand). Accepted: the administrator already controls the deployment; the role is not given to experts.
- No audit trigger on the table (the audit function expects an `id` key); `updated_by_user_id` and the application
  log record who changed a model.
