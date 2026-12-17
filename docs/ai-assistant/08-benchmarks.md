# 08. Benchmarks

Short form of `docs/experiments/TEMPLATE.md`. System-level measurement, not a thesis experiment.
**State on 2026-12-16: one user, sequential messages measured with the real model (from the dialogs); 10
concurrent users with the real model not captured.**

| | |
|---|---|
| Question | How long does a user wait for an answer, and does the service stay correct with 10 users at once? |
| Targets (proposals, not findings) | p95 of an answered message < 10 s; p50 reported; no 5xx with 10 concurrent users; cost per message reported. The alert `QoptAssistantSlow` uses the same 10 s |
| Setup | qopt-api with the assistant on ([deployment.md](deployment.md)); a project with PetClinic problems and one finished verification; k6 [`scripts/testing/load/assistant.js`](../../scripts/testing/load/assistant.js): 10 virtual users, each starts a conversation pinned to one problem, sends the prepared question and one typed follow-up |
| Metrics | k6 `assistant_answer_ms` (p50, p95, max) and `assistant_outcomes` by status; server-side `qopt_assistant_latency_seconds`, `AnswerSources.latencyMs`, `qopt_assistant_tokens_total`, `qopt_assistant_cost_usd_total` |
| Baseline | none that is meaningful: the platform had no chat before. The comparison is against the target |

## Results

| Measurement | Value |
|---|---|
| p50 / p95 / max of an answered message, 1 user, sequential (n = 10) | server (`latencyMs`) 1363 / 2281 / 2281 ms; client 1448 / 2427 / 2427 ms; min 617 ms (server) |
| Answered messages over 10 s, 1 user | 0 of 10 |
| p50 / p95 / max with 10 concurrent users | **not captured: not run yet** |
| Share of 200 / 429 / 503 with 10 concurrent users | **not captured: not run yet** |
| Input / output tokens per message (median, n = 10) | 2943 / 192 (range 1259–3447 / 11–323); 25 168 / 1831 in total |
| Estimated cost per message (USD) | about 0.0012 on average (0.0121 for the 10 messages), computed from the tokens with the list prices of [deployment.md](deployment.md) (0.30 / 2.50 per million); not the provider's invoice; whether production sets the price variables was not checked |
| Fallback share | 0 of 10 (no fallback was configured on 2026-12-16). With the primary made unreachable on 2026-12-17: 7 of 7 answered by the fallback, client p50 4.5 s, max 7.3 s ([dialogs/fallback/](dialogs/fallback/README.md)) |
| Refusals before the model (5 cases) | client 92–132 ms, no tokens |

Source of the 1-user rows: the 10 answered messages of [dialogs/](dialogs/README.md) (typical-01 to -07 with one
follow-up, incorrect-05, incorrect-06), production, 2026-12-16 18:13–18:15 UTC, `gemini-3.5-flash-lite`,
`promptVersion` `35cea12c1cdf`, from a browser on a home network. p95 of 10 values is the maximum. The messages were
sent one after another with a 7 s pause, so this is latency without load, not the k6 run below. Answers with a tool
take 1.3–2.3 s on the server, answers without a tool 0.6–1.0 s.

**Measured instead: correctness under concurrency with the scripted test double.**
- `AssistantApiIT.servesTenConcurrentUsers`: 10 users with separate accounts send 3 messages each at the same time
  against qopt-api with real PostgreSQL and Redis (Testcontainers). Every message gets 200, and each conversation
  then holds exactly its own 6 messages.
- Rate limit (429 with `Retry-After`): `ConversationServiceTest.limitsMessagesPerMinuteWithRetryAfter`,
  `AssistantApiIT.limitsAUserAndTellsWhenToRetry`.
- The test double answers in milliseconds, so this says nothing about model latency.

## How to fill in this page
```bash
mkdir -p docs/ai-assistant/evidence
k6 run -e BASE_URL=https://$HOST -e TOKEN_URL=https://$KEYCLOAK/realms/qopt/protocol/openid-connect/token \
  -e SCRIPTS_CLIENT_SECRET=$SECRET -e PROJECT_ID=1 -e PROBLEM_ID=12 -e PROBLEM_TYPE=FULL_SCAN \
  --summary-export docs/ai-assistant/evidence/k6-assistant-summary.json scripts/testing/load/assistant.js
```
- Options of the script: `PROBLEM_TYPE` (`FULL_SCAN` or `N_PLUS_ONE`), `VUS` (default 10), `FOLLOW_UP` (text of the
  second message).
- All virtual users share one `qopt-scripts` account, so raise `QOPT_ASSISTANT_REQUESTS_PER_MINUTE` (default 10) for
  the run, or read the 429 answers as expected. Every message is a paid model call.
- For the 1-user row run the same command with `-e VUS=1`.
- Keep the raw summary in `docs/ai-assistant/evidence/` and copy the numbers into the table with the date, the models
  and `promptVersion`.
- Grafana: take the screenshot of the dashboard "QOPT assistant" (uid `qopt-assistant`) for the same time range by
  hand. `scripts/testing/load/grafana-screenshot.cjs` opens only the dashboard `qopt-service-overview`.

## Interpretation and limitations
For one user the target of 10 s is met with a wide margin (largest value 2.4 s at the client). Ten values from one
evening are a small sample: they say nothing about provider load at other times, about the tail beyond the maximum,
or about concurrency. The k6 run with 10 users is still needed for the "10 concurrent users" item. A k6 run measures one installation, one network path and the providers' load at that
time. It is not a general latency property of the models.
