# 09. Evidence

What exists, what was captured, and what is missing, with the reason. Nothing on this page or in `dialogs/` was
written by hand to look like model output.

## Captured (2026-12-03, build environment)
| Evidence | Where | Produced by |
|---|---|---|
| API examples of all five operations, including 422 injection, 429 with `retryAfterSeconds`, 503 | `docs/api/examples/{getAssistant,createConversation,getConversation,sendMessage,sendFeedback}/` | `ApiExamplesIT` against qopt-api with PostgreSQL and Redis; answers from the **scripted test double** (labelled in each summary). One example, `createConversation/503-store-down.json`, is hand-written and says so. |
| Test results | CI job of the pull request; locally `./mvnw -B -ntp -pl qopt-api verify`, `npm run verify` | unit, integration, contract, Vitest, Playwright (axe) |
| Alert-rule tests | `deploy/prometheus/alerts.test.yml` | `promtool test rules` in `scripts/ci/check-observability.sh` |

## Not captured
| Evidence | Reason | How to capture |
|---|---|---|
| 12+ dialogs with a real model (7 typical, 8 incorrect cases in `capture-dialogs.py`) | **not captured: no key**. No provider key was available, and `api.openai.com` was not reachable from the build environment | see below |
| Latency p50/p95, tokens, cost of a real model; k6 with 10 users | **not captured: no key** | [08-benchmarks.md](08-benchmarks.md) |
| Grafana screenshot of "QOPT assistant" after a real run | **not captured: no key** (and no deployed stack) | after the k6 run, `scripts/testing/load/grafana-screenshot.cjs` |
| Verified model ids and prices | provider pages not reachable on 2026-12-03 | open the pages, record the date in [deployment.md](deployment.md) |
| Running deployment | pending on diploma-prod-1 | [deployment.md](deployment.md) |

## Capture the dialogs
1. Run qopt-api with the assistant on and real keys ([deployment.md](deployment.md)), with the PetClinic data.
2. Note the ids of an open full-scan problem, an open N+1 problem and a finished verification.
3. Run:
   ```bash
   BASE_URL=https://$HOST TOKEN_URL=https://$KEYCLOAK/realms/qopt/protocol/openid-connect/token \
   SCRIPTS_CLIENT_SECRET=$SECRET PROJECT_ID=1 FULL_SCAN_PROBLEM=12 N_PLUS_ONE_PROBLEM=13 VERIFICATION_ID=302 \
   python3 scripts/assistant/capture-dialogs.py
   ```
   The script writes `dialogs/raw/<case>.json` (requests, statuses, `Retry-After`, full response bodies, client wall
   time) and `dialogs/<case>.md`.
4. **Forced provider failure.** Restart qopt-api with `QOPT_ASSISTANT_BASE_URL` and
   `QOPT_ASSISTANT_FALLBACK_BASE_URL` pointing to an unreachable address (for example `http://127.0.0.1:9/v1`), then:
   ```bash
   python3 scripts/assistant/capture-dialogs.py incorrect-08-forced-failure
   ```
   It must show 503 `ASSISTANT_UNAVAILABLE`. Restore the URLs afterwards.
5. Commit `dialogs/` and record the date, the models and `promptVersion` (`GET /assistant`) in
   [dialogs/README.md](dialogs/README.md).

The incorrect cases that are refused before any model call (empty, 5000 characters, injection in English and
Russian, a foreign project id) need no model answer. They still need a running qopt-api with the assistant on, which
in turn needs a configured primary model. They were therefore not captured from a running stack either. The same
refusals are covered by `AssistantApiIT` and by the recorded API examples.
