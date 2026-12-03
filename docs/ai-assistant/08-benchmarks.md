# 08. Benchmarks

Uses `docs/experiments/TEMPLATE.md` in short form. This is a System-level measurement, not a thesis experiment.

- **Question.** How long does a user wait for an answer, and does the service stay correct with 10 users at once?
- **Targets (proposals, not findings).** p95 of an answered message < 10 s; p50 reported; no 5xx with 10 concurrent
  users; cost per message reported. The alert `QoptAssistantSlow` uses the same 10 s.
- **Setup.**
  - qopt-api with the assistant on, the recommended primary and fallback ([deployment.md](deployment.md)), the
    PetClinic project with its problems and at least one finished verification;
  - k6 [`scripts/testing/load/assistant.js`](../../scripts/testing/load/assistant.js): 10 virtual users, each starts a
    conversation pinned to one problem, asks the prepared question and one typed follow-up;
  - `QOPT_ASSISTANT_REQUESTS_PER_MINUTE` raised for the run, because all virtual users share one `qopt-scripts`
    account.
- **Metrics.** k6 `assistant_answer_ms` (p50, p95, max), status counts; server-side
  `qopt_assistant_latency_seconds` and `AnswerSources.latencyMs`; tokens and estimated cost from
  `qopt_assistant_tokens_total` and `qopt_assistant_cost_usd_total`.
- **Baseline.** None that is meaningful: the platform had no chat before. The comparison is against the target.

## Results

| Measurement | Value |
|---|---|
| p50 / p95 / max of an answered message, 1 user | **not captured: no key** |
| p50 / p95 / max with 10 concurrent users | **not captured: no key** |
| Share of 200 / 429 / 503 with 10 concurrent users | **not captured: no key** |
| Input / output tokens per message (median) | **not captured: no key** |
| Estimated cost per message (USD) | **not captured: no key**; formula in [02-architecture.md](02-architecture.md) |
| Fallback share | **not captured: no key** |

What was measured instead: correctness under concurrency with the scripted test double. In
`AssistantApiIT.servesTenConcurrentUsers`, 10 users with separate accounts send 3 messages each at the same time
against qopt-api with real PostgreSQL and Redis (Testcontainers). Every message gets 200, and each conversation then holds
exactly its own 6 messages. The rate limit itself (one user reaching it, 429 with `Retry-After`) is tested in
`ConversationServiceTest.limitsMessagesPerMinuteWithRetryAfter` and `AssistantApiIT.limitsAUserAndTellsWhenToRetry`.
The test double answers in milliseconds, so this says nothing about model latency.

## How to fill in this page
```bash
k6 run -e BASE_URL=https://$HOST -e TOKEN_URL=https://$KEYCLOAK/realms/qopt/protocol/openid-connect/token \
  -e SCRIPTS_CLIENT_SECRET=$SECRET -e PROJECT_ID=1 -e PROBLEM_ID=12 -e PROBLEM_TYPE=FULL_SCAN \
  --summary-export docs/ai-assistant/evidence/k6-assistant-summary.json scripts/testing/load/assistant.js
```
Keep the raw summary in `docs/ai-assistant/evidence/` and copy the numbers into the table above with the date, the
models and `promptVersion`. Then take the Grafana screenshot of the dashboard "QOPT assistant" for the same time range
(`scripts/testing/load/grafana-screenshot.cjs`).

## Interpretation and limitations
To be written after a run. A k6 run measures one installation, one network path and the providers' load at that
time. It is not a general latency property of the models.
