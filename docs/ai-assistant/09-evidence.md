# 09. Evidence

State on 2026-12-16. Nothing on this page or in `dialogs/` was written by hand to look like model output.

## Captured
| Evidence | Where | Produced by |
|---|---|---|
| API examples of all five operations, including 422 injection, 429 with `retryAfterSeconds`, 503 | `docs/api/examples/{getAssistant,createConversation,getConversation,sendMessage,sendFeedback}/` | `ApiExamplesIT` against qopt-api with PostgreSQL and Redis; answers from the **scripted test double** (labelled in each summary). `createConversation/503-store-down.json` is hand-written and says so |
| Test results | CI of pull request 259 and of `main`; locally `./mvnw -B -ntp -pl qopt-api verify`, `npm run verify` | unit, integration, contract, Vitest, Playwright (axe) |
| Alert-rule tests | `deploy/prometheus/alerts.test.yml` | `promtool test rules` in `scripts/ci/check-observability.sh` |
| Running platform | https://qopt.kulebiakin.com (`docs/backend/deployment.md` 11.8) | deployment of 2026-12-07; the assistant is **on** there since 19:23 UTC (`gemini-3.5-flash-lite`; fallback `gpt-4.1-mini` since 2026-12-17) |
| One completed dialog with a real model in production | [deployment.md](deployment.md), state paragraph | the owner opened the assistant on problem 3 of `petclinic-demo` on 2026-12-07, 21:45 UTC; figures from the log of qopt-api (`get_problem`, 3015 input and 304 output tokens, 2.3 s). No transcript and no screenshot were kept |
| Model id and prices of the primary | [deployment.md](deployment.md), table "Providers" | read from the provider's model list and pricing page on 2026-12-07 |
| 14 of the 15 dialog cases with the real model in production (7 typical, 7 incorrect): all five tools chosen by the model, a follow-up, Russian, refusals before the model and by the model | [dialogs/](dialogs/README.md): `raw/<case>.json` (unchanged response bodies with tokens, latency, trace id) and `<case>.md`; checked against the stored data in [dialogs/review.md](dialogs/review.md) | `capture-dialogs.py --browser-script` run in the signed-in SPA on 2026-12-16, 18:13–18:15 UTC, then `--import`. The JSON was copied out of the browser and compared by SHA-256 with the original before import |
| Latency and tokens of the real model, one user, 10 answered messages | [08-benchmarks.md](08-benchmarks.md) | the same run |
| Fallback of a second vendor in production: 6 cases answered by OpenAI `gpt-4.1-mini` with `fallbackUsed: true` | [dialogs/fallback/](dialogs/fallback/README.md) (raw JSON, transcripts, review) | primary pointed to `http://127.0.0.1:9/v1` for one deployment on 2026-12-17, run 11:01–11:03 UTC, then restored; same browser method and SHA-256 check |

## Not captured
| Evidence | Reason | How to capture |
|---|---|---|
| Case `incorrect-08-forced-failure` with the real deployment (503 after retry and fallback) | **not captured: not run yet**; needs two redeployments with broken provider URLs. `ModelRouterTest` and `AssistantApiIT.fallsBackAndThenAnswers503` cover it with the test double | step 3 below |
| k6 with 10 concurrent users against the real model | **not captured: not run yet**; needs the `qopt-scripts` secret and a raised rate limit | [08-benchmarks.md](08-benchmarks.md) |
| Repeated runs of the dialogs (variation of answers) | not done: one run per case | run the script again |
| Conversation for an existing project the account cannot see | not tried: case incorrect-07 uses a project id that does not exist | a second account |
| Grafana screenshot of "QOPT assistant" after a real run | **not captured: not run yet** | by hand in the browser, dashboard uid `qopt-assistant`; `scripts/testing/load/grafana-screenshot.cjs` opens only `qopt-service-overview` |
| Screenshot of the chat in the SPA with a real answer | **not captured: not run yet** | by hand in the browser |
| The cost metric `qopt_assistant_cost_usd_total` in production | not checked; the cost in [08](08-benchmarks.md) is computed from the tokens and the list prices | Grafana |

## Capture the dialogs
The whole ordered list, with the prerequisites, is the checklist at the end of the [README](README.md).

1. Run qopt-api with the assistant on and a real key ([deployment.md](deployment.md)). The project must hold an open
   full-scan problem, an open N+1 problem and a finished verification (PetClinic data).
2. Run (with a client secret; without one, see "Browser mode" in the header of the script: it prints a script for
   the developer console of the signed-in SPA and imports its output):
   ```bash
   BASE_URL=https://$HOST TOKEN_URL=https://$KEYCLOAK/realms/qopt/protocol/openid-connect/token \
   SCRIPTS_CLIENT_SECRET=$SECRET PROJECT_ID=1 FULL_SCAN_PROBLEM=12 N_PLUS_ONE_PROBLEM=13 VERIFICATION_ID=302 \
   python3 scripts/assistant/capture-dialogs.py
   ```
   - `QOPT_TOKEN=<bearer token>` replaces `TOKEN_URL` and `SCRIPTS_CLIENT_SECRET`.
   - `FOREIGN_PROJECT_ID` (default 999999) is the project of the case `incorrect-07`.
   - Case names as arguments run only those cases. Without arguments all cases except the forced failure run.
   - Output: `dialogs/raw/<case>.json` (requests, statuses, `Retry-After`, full response bodies, client wall time)
     and `dialogs/<case>.md`.
3. **Forced provider failure.** Restart qopt-api with `QOPT_ASSISTANT_BASE_URL` and
   `QOPT_ASSISTANT_FALLBACK_BASE_URL` pointing to an unreachable address (for example `http://127.0.0.1:9/v1`), then:
   ```bash
   python3 scripts/assistant/capture-dialogs.py incorrect-08-forced-failure
   ```
   It must show 503 `ASSISTANT_UNAVAILABLE`. Restore the URLs afterwards.
4. Commit `dialogs/` and record the date, the models and `promptVersion` (`GET /assistant`) in
   [dialogs/README.md](dialogs/README.md).

The cases refused before any model call (empty, 5000 characters, injection in English and Russian, a non-existent
project) were captured in production on 2026-12-16 with the other cases. `AssistantApiIT` and the recorded API
examples cover the same refusals with the test double.
