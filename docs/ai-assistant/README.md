# Query tuning assistant (AI assistant / chatbot criterion)

A chat in the SPA that explains, in English or Russian, the problems the platform found and the verification
results. It reads the platform's own data with five read-only tools. Decision:
[ADR 0046](../decisions/0046-query-tuning-chat-assistant.md), which amends
[ADR 0027](../decisions/0027-ai-assistant-behind-the-verification-gate.md).

## State on 2026-12-17
| Item | State |
|---|---|
| Built | merged (PR 259); automated tests use a scripted model double |
| Deployed | https://qopt.kulebiakin.com since 2026-12-07; chat on (`gemini-3.5-flash-lite`, fallback OpenAI `gpt-4.1-mini` since 2026-12-17) ([deployment.md](deployment.md)) |
| Real model (2026-12-16) | 14 of 15 dialog cases (7 typical, 7 incorrect) kept with tokens, latency, trace id, checked by hand ([review.md](dialogs/review.md)): all five tools used, history kept, Russian answered, off-topic and destructive requests refused |
| Speed and cost (1 user, 10 messages) | p50 1.4 s, max 2.4 s, none over 10 s; median 2943 input / 192 output tokens; about 0.0012 USD per message ([08-benchmarks.md](08-benchmarks.md)) |
| Fallback (2026-12-17) | primary made unreachable: six cases answered by `gpt-4.1-mini`, `fallbackUsed: true` ([dialogs/fallback/](dialogs/fallback/README.md)) |
| Found | typical-02 gives a wrong count and mislabels a ratio; empty and too long messages answer `VALIDATION_FAILED`, not `ASSISTANT_INPUT_REFUSED` |
| Not proven | 10 concurrent users with the real model (k6); forced failure of both providers (case 8); Grafana and chat screenshots. Project data is demo data loaded into production |

## Criterion → implementation → check

Tests: `./mvnw -B -ntp -pl qopt-service-commons,qopt-api verify` (Java), `cd qopt-web && npm run verify` (SPA),
`bash scripts/ci/check-observability.sh` (dashboard, alerts). Paths under `service/`, `web/`, `persistence/` are in
`qopt-api/.../api/assistant/`.

| Criterion item | Where implemented | How to check | State |
|---|---|---|---|
| **Materials** | | | |
| Description, audience, use cases | [01-description.md](01-description.md) | read | done |
| Architecture diagram, model choice | [02-architecture.md](02-architecture.md) | read | done; model ids and prices UNVERIFIED |
| System prompt explained, 3 templates | [03-prompts.md](03-prompts.md), `qopt-api/src/main/resources/assistant/` | `PromptDocumentationTest` (doc equals files) | done |
| Typical dialogs, 10+ dialogs with incorrect requests | [dialogs/](dialogs/README.md) (15 cases: 7 typical, 8 incorrect), `scripts/assistant/capture-dialogs.py` | [review.md](dialogs/review.md); rerun with `capture-dialogs.py` | 14 of 15 captured in production (2026-12-16); forced failure not captured |
| API description | [04-api.md](04-api.md), `docs/api/openapi.yaml` 0.11.0, `docs/api/examples/` | `OpenApiContractIT`, `ApiExamplesIT`, Swagger UI | done; examples come from the test double and say so |
| Limitations | [05-limitations.md](05-limitations.md) | read | done |
| User guide | [06-user-guide.md](06-user-guide.md) | read | done; no screenshots |
| Demonstration script for the review, with the live switch to the fallback | [10-demo.md](10-demo.md) | follow it on production | written 2026-12-17 |
| Deployed application | https://qopt.kulebiakin.com, [deployment.md](deployment.md) | sign in, open a problem | platform deployed; assistant on; 14 of 15 dialog cases captured (2026-12-16) |
| **Minimum level** | | | |
| UI → back end → LLM API, model integration separate | `web/AssistantController` → `service/ConversationService` → `service/llm/LlmClient` | `ArchitectureTest`, `AssistantApiIT` | done |
| Model through an API (OpenAI-compatible, JDK HttpClient) | `service/llm/OpenAiCompatibleClient` | `OpenAiCompatibleClientTest` (local HTTP server) | done; 10 answered messages with the real provider in production (2026-12-16) |
| Input validation: 1–2000 characters, NFC, control characters | `service/guard/InputGuard` | `InputGuardTest`, `AssistantApiIT.refusesBadInputBeforeAnyModel` | done |
| Prompt injection filter (EN/RU patterns from configuration) | `InputGuard`, `application.yml` `qopt.assistant.chat.injection-patterns` | same tests | done |
| Scope (off-topic) and answer language | system prompt, `LanguageDetector` | [03-prompts.md](03-prompts.md), dialogs incorrect-05, incorrect-06, typical-05 | done; refusals and Russian answer captured with the real model |
| Provider errors: one retry on 429/5xx/timeout, fallback, then 503 | `service/llm/ModelRouter` | `ModelRouterTest`, `AssistantApiIT.fallsBackAndThenAnswers503` | done |
| Rate limit per user (429 + `Retry-After`), daily token budget | `service/UsageLimits`, `persistence/UsageCounters` | `AssistantApiIT.limitsAUserAndTellsWhenToRetry` | done |
| Keys in environment variables only | `AssistantProperties`, `.env.example` (names only) | gitleaks in CI | done |
| Logging without message text or SQL | `ConversationService`, `OpenAiCompatibleClient` | `ConversationServiceTest.logsNeverContainMessageTextOrSql` | done |
| Chat UI: typing indicator, error with retry, new conversation, hidden when off | `qopt-web/src/features/ask-assistant` | Vitest (incl. Cyrillic), axe, Playwright `e2e/assistant.spec.ts` | done |
| Visible entry points: "Explain the top problem" pill on the Problems page ([ADR 0061](../decisions/0061-ui-refresh-with-small-charts.md), replaces the hint banner), "Ask AI" in the problem details, chat beside them with offered questions ([ADR 0083](../decisions/0083-ask-ai-beside-a-description.md), [ADR 0081](../decisions/0081-problem-as-a-short-list-and-a-wide-panel.md)) | `ExplainTopButton`, `AskAiButton`, `AssistantPanel` (side layout) | `ProblemsPage.test.tsx`, `e2e/assistant.spec.ts` | done; in production since 2026-12-17 |
| History within a session: Redis, 24 h, last 20 messages; reopening a problem continues its conversation, "History" lists earlier ones in this browser (ADR 0052) | `persistence/ConversationStore`; `qopt-web/src/features/ask-assistant/model/history.ts` | `ConversationServiceTest`; Vitest of the panel | done; list per browser (PR 303) |
| Dictation of a question: "Dictate" next to "Send", browser speech recognition, text reviewed before sending ([ADR 0053](../decisions/0053-dictation-in-the-assistant-with-the-web-speech-api.md)) | `qopt-web/src/features/ask-assistant/model/useDictation.ts`, `DictationButton` | `useDictation.test.ts`, `Dictation.test.tsx` | done (PR 304); Chrome, Edge, Safari; not Firefox |
| Answer under 10 s | [08-benchmarks.md](08-benchmarks.md), k6 `scripts/testing/load/assistant.js` | dialogs (1 user); k6 against a stack with a key | 1 user: max 2.4 s of 10 messages (2026-12-16); under load **not captured** |
| 10 concurrent users | `AssistantApiIT.servesTenConcurrentUsers` (test double); k6 | the test in CI; k6 needs a key | test done; k6 not run |
| Access: `Action.ASK_ASSISTANT`, project scope | `security/Action`, `service/tool/ProjectScope` | `ActionTest`, `MethodSecurityIT` | done |
| **Maximum level** | | | |
| Tool use, 6 tools: `list_problems`, `get_problem`, `list_suggestions`, `get_suggestion` (ADR 0068), `get_verification_result`, `summarize_plan_change` | `service/tool/*`; `sources.tools` on every answer | `AssistantApiIT` (tools read the test database), `PlanDiffTest`, `docs/api/examples/sendMessage/200-*.json` | done; the real model chose each of the five tools in the dialogs |
| Monitoring: metrics `qopt_assistant_*` (latency, tokens, cost, feedback), dashboard, alerts | `AssistantMetrics`, `deploy/grafana/dashboards/assistant.json`, `deploy/prometheus/alerts.yml` | `AssistantMetricsTest`, `scripts/ci/check-observability.sh` (promtool) | done; screenshot after a real run not captured |
| Several models: primary and fallback of a second vendor | `ModelRouter`, `QOPT_ASSISTANT_FALLBACK_*` | `ModelRouterTest`; [dialogs/fallback/](dialogs/fallback/README.md) | done: Gemini primary, OpenAI fallback in production, fallback shown with the primary unreachable; no selection by request |
| Sources on every answer, label "Generated, not tested", SQL flags | `AssistantViews`, `AnswerCheck` | `AnswerCheckTest`, `AssistantPanel.test.tsx` | done |
| Developer documentation, OpenAPI, benchmarks | [07-developer-guide.md](07-developer-guide.md), `docs/api/openapi.yaml`, [08](08-benchmarks.md) | Spectral, `OpenApiContractIT` | guide done; benchmarks not captured |
| RAG, streaming, summarization of long history, personalization, multimodality | none | none | not done ([05](05-limitations.md)) |

## Documents
[01 Description](01-description.md) · [02 Architecture](02-architecture.md) · [03 Prompts](03-prompts.md) ·
[04 API](04-api.md) · [05 Limitations](05-limitations.md) · [06 User guide](06-user-guide.md) ·
[07 Developer guide](07-developer-guide.md) · [08 Benchmarks](08-benchmarks.md) · [09 Evidence](09-evidence.md) · [10 Demo](10-demo.md) ·
[Deployment](deployment.md) · [Dialogs](dialogs/README.md)

## Still open
`$SECRET` = secret of the Keycloak client `qopt-scripts` (in Coolify); `$KC` = `https://qopt-auth.kulebiakin.com`.
Steps 1-6 of the original list (prices, data, account, switch-on, check, dialogs) are done; see the state above.

| Step | How |
|---|---|
| Load (10 virtual users, 20 paid messages) | raise `QOPT_ASSISTANT_REQUESTS_PER_MINUTE` (and the daily budget) first, then the command below |
| Screenshots | dashboard `https://qopt-grafana.kulebiakin.com/d/qopt-assistant` for the run's time range and the chat panel, into `docs/ai-assistant/evidence/` (`grafana-screenshot.cjs` opens only `qopt-service-overview`) |
| Forced failure (optional 15th case) | both base URLs unreachable, redeploy, `python3 scripts/assistant/capture-dialogs.py incorrect-08-forced-failure` (variables below), restore, redeploy (about 3 min down each time) |
| Write down | results table of [08-benchmarks.md](08-benchmarks.md); date, models, `promptVersion` in [dialogs/README.md](dialogs/README.md); rows of [09-evidence.md](09-evidence.md) to "Captured"; states here and in [05](05-limitations.md); restore the limits |
| Send | demo account on https://qopt.kulebiakin.com ([demo-account.md](../demo-account.md), refresh the dates first), then the letter with the links to the repository, this README and the application |

```bash
mkdir -p docs/ai-assistant/evidence
k6 run -e BASE_URL=https://qopt.kulebiakin.com -e TOKEN_URL=$KC/realms/qopt/protocol/openid-connect/token \
  -e SCRIPTS_CLIENT_SECRET=$SECRET -e PROJECT_ID=<id> -e PROBLEM_ID=<id> -e PROBLEM_TYPE=FULL_SCAN \
  --summary-export docs/ai-assistant/evidence/k6-assistant-summary.json scripts/testing/load/assistant.js
# dialogs (rerun):
BASE_URL=https://qopt.kulebiakin.com TOKEN_URL=$KC/realms/qopt/protocol/openid-connect/token \
SCRIPTS_CLIENT_SECRET=$SECRET PROJECT_ID=<id> FULL_SCAN_PROBLEM=<id> N_PLUS_ONE_PROBLEM=<id> \
VERIFICATION_ID=<id> python3 scripts/assistant/capture-dialogs.py
```
