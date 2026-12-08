# 08. Benchmarks

Short form of `docs/experiments/TEMPLATE.md`. System-level measurement, not a thesis experiment.
**State on 2026-12-07: no run with a real model; every value below is not captured.**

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
| p50 / p95 / max of an answered message, 1 user | **not captured: not run yet** |
| p50 / p95 / max with 10 concurrent users | **not captured: not run yet** |
| Share of 200 / 429 / 503 with 10 concurrent users | **not captured: not run yet** |
| Input / output tokens per message (median) | **not captured: not run yet** |
| Estimated cost per message (USD) | **not captured: not run yet**; formula in [02-architecture.md](02-architecture.md) |
| Fallback share | **not captured: not run yet** |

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
To be written after a run. A k6 run measures one installation, one network path and the providers' load at that
time. It is not a general latency property of the models.
