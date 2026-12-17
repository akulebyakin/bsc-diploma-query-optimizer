# Deployment

The assistant runs inside qopt-api. Turning it on is a configuration change: no migration and no new container.

**State on 2026-12-07.** The platform is deployed at https://qopt.kulebiakin.com (`docs/backend/deployment.md`
section 11.8). **The chat is switched on there** since deployment `uno6hdha0wp2l68npdt2vo5z` (19:23 UTC): primary
`gemini-3.5-flash-lite` through Google's OpenAI-compatible endpoint, no fallback. qopt-api started with these settings
and the smoke check passed. `GET /api/v1/assistant` answers 200 with the model id. **The chat did not answer at first**
(first try 20:15 UTC, problem 3 of `petclinic-demo`): the first model call returned a tool call and `get_problem`
ran, the second call (with the tool result) was refused with HTTP 400, and the SPA shows "no language model
responded". Cause, reproduced with the key outside the platform: Gemini returns a thought signature in
`extra_content` of a tool call and refuses the next request without it; `OpenAiCompatibleClient` dropped the field.
Fixed in the client, which now sends `extra_content` back unchanged (pull request 275, image `4cbe45031ba6`,
deployment `adpmrokkt4x7hh1vskczsykf`, 21:01 UTC). **First completed dialog** at 21:45 UTC on the same problem:
`get_problem`, then an answer; 3015 input and 304 output tokens, 2.3 s (log of qopt-api). One dialog is no
evaluation: quality, the other tools and Russian are not checked. Seen in it: the SPA showed the Markdown code fence
of the answer as plain text (formatted since pull request 278). `gemini-2.5-flash-lite` is no alternative: the endpoint answers 404 for it (closed to
new users).

## Settings
Environment variables of qopt-api; names in `.env.example`. In production the values are variables of the Coolify
application `qopt-platform`, never files of the repository.

Passed to the container by `deploy/compose.prod.yml`:

| Variable | Default | Meaning |
|---|---|---|
| `QOPT_ASSISTANT_CHAT_ENABLED` | `false` | Turns the chat on. While false, every assistant operation answers 404 and the SPA hides it |
| `QOPT_ASSISTANT_BASE_URL` | empty | OpenAI-compatible base URL of the primary, without `/chat/completions` |
| `QOPT_ASSISTANT_MODEL` | empty | Model id of the primary |
| `QOPT_ASSISTANT_API_KEY` | empty | Key of the primary (**secret**) |
| `QOPT_ASSISTANT_REASONING_EFFORT` | empty | Sent as `reasoning_effort` when set (e.g. `low`); leave empty for a model without it |
| `QOPT_ASSISTANT_INPUT_PRICE`, `QOPT_ASSISTANT_OUTPUT_PRICE` | `0` | USD per million tokens, for the cost metric only |
| `QOPT_ASSISTANT_FALLBACK_BASE_URL`, `…_MODEL`, `…_API_KEY` (**secret**), `…_INPUT_PRICE`, `…_OUTPUT_PRICE` | empty, `0` | The same for the fallback; empty = no fallback |
| `QOPT_ASSISTANT_REQUESTS_PER_MINUTE` | `10` | Messages per user and minute |
| `QOPT_ASSISTANT_DAILY_TOKEN_BUDGET` | `200000` | Tokens per user and UTC day |

Read by qopt-api (`application.yml`) but **not passed by `deploy/compose.prod.yml`**, so production uses the defaults
until the compose file passes them:

| Variable | Default | Meaning |
|---|---|---|
| `QOPT_ASSISTANT_TIMEOUT`, `QOPT_ASSISTANT_FALLBACK_TIMEOUT` | `20s` | Timeout of one model call |
| `QOPT_ASSISTANT_MAX_OUTPUT_TOKENS`, `QOPT_ASSISTANT_FALLBACK_MAX_OUTPUT_TOKENS` | `1200` | Output limit of one model call |
| `QOPT_ASSISTANT_FALLBACK_REASONING_EFFORT` | empty | `reasoning_effort` of the fallback |
| `QOPT_ASSISTANT_MAX_MESSAGE_LENGTH` | `2000` | Characters (code points) per message |
| `QOPT_ASSISTANT_HISTORY_TTL`, `QOPT_ASSISTANT_HISTORY_MESSAGES` | `24h`, `20` | Conversation lifetime and length |
| `QOPT_ASSISTANT_MAX_TOOL_ROUNDS`, `QOPT_ASSISTANT_TOOL_RESULT_CHARS` | `4`, `6000` | Tool loop bounds |

`QOPT_ASSISTANT_ENABLED` and `QOPT_ASSISTANT_PROVIDER` belong to the **worker's** batch assistant (ADR 0027) and are
unrelated. Start-up of qopt-api fails when the chat is on but the primary model is not configured.

## Providers
| Role | Base URL | Model id | Prices (USD / 1M tokens, in / out) | Checked |
|---|---|---|---|---|
| Primary in production | `https://generativelanguage.googleapis.com/v1beta/openai` | `gemini-3.5-flash-lite` | 0.30 / 2.50 (output includes thinking tokens), paid tier | id from the endpoint's model list, prices from https://ai.google.dev/gemini-api/docs/pricing, both read 2026-12-07 |
| Fallback in production (since 2026-12-17) | `https://api.openai.com/v1` | `gpt-4.1-mini` (reported as `gpt-4.1-mini-2025-04-14`) | 0.40 / 1.60 | prices from https://developers.openai.com pricing page, read 2026-12-17; model id as the API reported it in the [fallback dialogs](dialogs/fallback/README.md) |
| Alternative of ADR 0046 | `https://api.openai.com/v1` | `gpt-5-mini` (`reasoning_effort=low`) | UNVERIFIED | not checked |

ADR 0046 names OpenAI as primary and Gemini as fallback. Production runs the other way round, Gemini as primary and
OpenAI as fallback, because the Gemini key came first and works. The fallback was added on 2026-12-17: the four
`QOPT_ASSISTANT_FALLBACK_*` variables above and the key (only in Coolify). `gpt-4.1-mini` was chosen because it takes
tools in Chat Completions without `reasoning_effort`, and `compose.prod.yml` does not pass
`QOPT_ASSISTANT_FALLBACK_REASONING_EFFORT`; newer OpenAI models that need it would require that variable first.
`GET /api/v1/assistant` answers `"fallbackModel":"gpt-4.1-mini"`. The fallback answered six cases while the primary was
made unreachable for one deployment ([dialogs/fallback/](dialogs/fallback/README.md)). Whether the key is on the free or the paid tier is not
recorded; on the free tier the cost metric shows list prices, not spending.

## Switch on in production
The full list, with data, dialogs and benchmarks, is the checklist at the end of the [README](README.md).

1. Set the variables in Coolify. Keep the keys only there.
2. Redeploy (Deploy in Coolify, or `scripts/deploy/coolify-deploy.sh`). A deployment recreates every container: about
   3 minutes without service.
3. Check:
   ```bash
   curl -s -H "Authorization: Bearer $TOKEN" https://qopt.kulebiakin.com/api/v1/assistant
   ```
   It must answer 200 with the configured model ids. Then open a problem in the SPA. A first message shows whether
   the VM reaches the provider hosts over HTTPS.
4. The dashboard "QOPT assistant" and the alert group `qopt-assistant` are provisioned from `deploy/`; nothing to
   import.

## Turn it off
Set `QOPT_ASSISTANT_CHAT_ENABLED=false` and redeploy. The button disappears for every user. Conversations in Redis
expire after 24 h.
