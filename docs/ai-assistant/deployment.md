# Deployment

The assistant runs inside qopt-api. Turning it on is a configuration change: no migration and no new container.
**State on 2026-12-03: not deployed. Do not link a URL until it answers.**

## Settings
All are environment variables of qopt-api. `deploy/compose.prod.yml` passes them through, and `.env.example` lists
the names. Values belong in the VM's `.env` (git-ignored) or the secret store, never in the repository.

| Variable | Default | Meaning |
|---|---|---|
| `QOPT_ASSISTANT_CHAT_ENABLED` | `false` | Turns the chat on. While false, every assistant operation answers 404 and the SPA hides it |
| `QOPT_ASSISTANT_BASE_URL` | - | OpenAI-compatible base URL of the primary, without `/chat/completions` |
| `QOPT_ASSISTANT_MODEL` | - | Model id of the primary |
| `QOPT_ASSISTANT_API_KEY` | - | Key of the primary (**secret**) |
| `QOPT_ASSISTANT_REASONING_EFFORT` | empty | Sent as `reasoning_effort` when set (e.g. `low`); leave empty for a model without it |
| `QOPT_ASSISTANT_INPUT_PRICE`, `QOPT_ASSISTANT_OUTPUT_PRICE` | `0` | USD per million tokens, for the cost metric only |
| `QOPT_ASSISTANT_TIMEOUT` | `20s` | Timeout of one model call |
| `QOPT_ASSISTANT_FALLBACK_BASE_URL`, `…_MODEL`, `…_API_KEY` (**secret**), `…_REASONING_EFFORT`, `…_INPUT_PRICE`, `…_OUTPUT_PRICE`, `…_TIMEOUT` | - | The same for the fallback; empty = no fallback |
| `QOPT_ASSISTANT_REQUESTS_PER_MINUTE` | `10` | Messages per user and minute |
| `QOPT_ASSISTANT_DAILY_TOKEN_BUDGET` | `200000` | Tokens per user and UTC day |
| `QOPT_ASSISTANT_MAX_MESSAGE_LENGTH` | `2000` | Characters (code points) per message |
| `QOPT_ASSISTANT_HISTORY_TTL`, `QOPT_ASSISTANT_HISTORY_MESSAGES` | `24h`, `20` | Conversation lifetime and length |
| `QOPT_ASSISTANT_MAX_TOOL_ROUNDS`, `QOPT_ASSISTANT_TOOL_RESULT_CHARS` | `4`, `6000` | Tool loop bounds |

`QOPT_ASSISTANT_ENABLED` and `QOPT_ASSISTANT_PROVIDER` belong to the **worker's** batch assistant (ADR 0027) and are
unrelated.

## Recommended providers (UNVERIFIED on 2026-12-03)
| Role | Base URL | Model id | Prices (USD / 1M tokens, in / out) | Checked |
|---|---|---|---|---|
| Primary | `https://api.openai.com/v1` | `gpt-5-mini` (`reasoning_effort=low`) | UNVERIFIED | not reachable from the build environment |
| Fallback | `https://generativelanguage.googleapis.com/v1beta/openai` | Gemini Flash-Lite, exact id UNVERIFIED | UNVERIFIED | endpoint answers 400 "Missing or invalid Authorization header" without a key (2026-12-03) |

Before you deploy, open the providers' model and pricing pages, fill in the ids and prices above with the date, and
set the price variables.

## Steps on diploma-prod-1
1. Add the variables to the VM's `.env`. Keep both keys only there.
2. Redeploy qopt-api (`scripts/deploy/coolify-deploy.sh` or the usual compose command).
3. Check:
   ```bash
   curl -s -H "Authorization: Bearer $TOKEN" https://$HOST/api/v1/assistant
   ```
   It must answer 200 with the configured model ids. Then open a problem in the SPA.
4. Make sure the outbound HTTPS of the VM reaches both provider hosts.
5. Import is automatic: the dashboard "QOPT assistant" and the alert group `qopt-assistant` are provisioned from
   `deploy/`.
6. Capture the dialogs and benchmarks ([09-evidence.md](09-evidence.md)).

## Turn it off
Set `QOPT_ASSISTANT_CHAT_ENABLED=false` and redeploy qopt-api. The button disappears for every user. Conversations in
Redis expire after 24 h.
