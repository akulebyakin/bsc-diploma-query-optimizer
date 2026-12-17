# Query tuning assistant (AI assistant / chatbot criterion)

A chat in the SPA that explains, in English or Russian, the problems the platform found and the verification
results. It reads the platform's own data with five read-only tools. Decision:
[ADR 0046](../decisions/0046-query-tuning-chat-assistant.md), which amends
[ADR 0027](../decisions/0027-ai-assistant-behind-the-verification-gate.md).

## State on 2026-12-17: minimum level shown with the real model, fallback shown; three items still open
- **Built and merged** (pull request 259, `main`). Automated tests use a scripted test double of the model
  (`src/test`).
- **The platform is deployed** at https://qopt.kulebiakin.com since 2026-12-07. **The chat is switched on there**
  (`gemini-3.5-flash-lite`; fallback OpenAI `gpt-4.1-mini` since 2026-12-17) ([deployment.md](deployment.md)).
- **Proven with the real model in production (2026-12-16):** 14 of the 15 dialog cases, 7 typical and 7 incorrect
  ([dialogs/](dialogs/README.md)); every answer and refusal is kept unchanged with its tokens, latency and trace id,
  and checked by hand against the stored data ([dialogs/review.md](dialogs/review.md)). The model called all five
  tools, kept the history in a follow-up, answered in Russian, and refused off-topic and destructive requests. One
  user, 10 answered messages: p50 1.4 s, max 2.4 s at the client, none over 10 s; median 2943 input and 192 output
  tokens; about 0.0012 USD per message at list prices ([08-benchmarks.md](08-benchmarks.md)).
- **Found:** one answer (typical-02) gives a wrong count and mislabels a ratio; empty and too long messages are
  refused with `VALIDATION_FAILED`, not `ASSISTANT_INPUT_REFUSED` as the design says.
- **Fallback of a second vendor proven (2026-12-17):** with the primary made unreachable for one deployment, six
  cases were answered by OpenAI `gpt-4.1-mini` with `fallbackUsed: true` ([dialogs/fallback/](dialogs/fallback/README.md)).
- **Not proven:** 10 concurrent users with the real model (k6), the forced failure of both providers in production
  (case 8), the Grafana and chat screenshots. The project data is demonstration data loaded
  into production, not the result of an ingest there.
- Model ids and prices were read from the providers on 2026-12-07 (Gemini) and 2026-12-17 (OpenAI
  `gpt-4.1-mini`) ([deployment.md](deployment.md)).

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
| API description | [04-api.md](04-api.md), `docs/api/openapi.yaml` 0.10.0, `docs/api/examples/` | `OpenApiContractIT`, `ApiExamplesIT`, Swagger UI | done; examples come from the test double and say so |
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
| Visible entry points: hint on the Problems page, "Explain with AI assistant" with three offered questions, chat in the detail pane ([ADR 0051](../decisions/0051-visible-entry-points-of-the-ai-assistant.md)) | `AssistantHint`, `AskAssistantButton`, `AssistantPanel` (inline mode) | `AssistantHint.test.tsx`, `ProblemsPage.test.tsx`, `e2e/assistant.spec.ts` | done; in production since 2026-12-17 |
| History within a session: Redis, 24 h, last 20 messages; reopening a problem continues its conversation, "History" lists earlier ones in this browser (ADR 0052) | `persistence/ConversationStore`; `qopt-web/src/features/ask-assistant/model/history.ts` | `ConversationServiceTest`; Vitest of the panel | done; list per browser (PR 303) |
| Dictation of a question: "Dictate" next to "Send", browser speech recognition, text reviewed before sending ([ADR 0053](../decisions/0053-dictation-in-the-assistant-with-the-web-speech-api.md)) | `qopt-web/src/features/ask-assistant/model/useDictation.ts`, `DictationButton` | `useDictation.test.ts`, `Dictation.test.tsx` | done (PR 304); Chrome, Edge, Safari; not Firefox |
| Answer under 10 s | [08-benchmarks.md](08-benchmarks.md), k6 `scripts/testing/load/assistant.js` | dialogs (1 user); k6 against a stack with a key | 1 user: max 2.4 s of 10 messages (2026-12-16); under load **not captured** |
| 10 concurrent users | `AssistantApiIT.servesTenConcurrentUsers` (test double); k6 | the test in CI; k6 needs a key | test done; k6 not run |
| Access: `Action.ASK_ASSISTANT`, project scope | `security/Action`, `service/tool/ProjectScope` | `ActionTest`, `MethodSecurityIT` | done |
| **Maximum level** | | | |
| Tool use, 5 tools: `list_problems`, `get_problem`, `list_suggestions`, `get_verification_result`, `summarize_plan_change` | `service/tool/*`; `sources.tools` on every answer | `AssistantApiIT` (tools read the test database), `PlanDiffTest`, `docs/api/examples/sendMessage/200-*.json` | done; the real model chose each of the five tools in the dialogs |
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

## To finish after the provider key is set
`$SECRET` is the secret of the Keycloak client `qopt-scripts` (stored in Coolify). `$KC` is
`https://qopt-auth.kulebiakin.com`.

1. **Providers.** Open the providers' model and pricing pages; write the model ids, prices and the date into the
   table of [deployment.md](deployment.md).
2. **Data.** Production holds no project data yet (`docs/backend/deployment.md` 11.8). Ingest PetClinic (11.2 step 4),
   run an analysis and one verification (needs the database copy, 11.4). Note the project id, an open full-scan
   problem, an open N+1 problem and a finished verification.
3. **Account.** Set `QOPT_SCRIPTS_ACCOUNT_EMAIL` in Coolify to an existing account that can see that project (tokens of
   `qopt-scripts` act as this account; it is empty by default).
4. **Switch on.** In Coolify set `QOPT_ASSISTANT_CHAT_ENABLED=true`, `QOPT_ASSISTANT_BASE_URL`,
   `QOPT_ASSISTANT_MODEL`, `QOPT_ASSISTANT_API_KEY`, the two `…_PRICE` variables and, for the fallback,
   `QOPT_ASSISTANT_FALLBACK_*`. For the load run also raise `QOPT_ASSISTANT_REQUESTS_PER_MINUTE` (and
   `QOPT_ASSISTANT_DAILY_TOKEN_BUDGET` if the budget is reached). Redeploy.
5. **Check.** `curl -s -H "Authorization: Bearer $TOKEN" https://qopt.kulebiakin.com/api/v1/assistant` answers 200
   with the model ids; in the SPA a problem shows **Explain with AI assistant**.
6. **Dialogs** (14 of the 15 cases; done on 2026-12-16 in browser mode, see the header of the script; the 15th
   case is the forced failure of step 9):
   ```bash
   BASE_URL=https://qopt.kulebiakin.com TOKEN_URL=$KC/realms/qopt/protocol/openid-connect/token \
   SCRIPTS_CLIENT_SECRET=$SECRET PROJECT_ID=<id> FULL_SCAN_PROBLEM=<id> N_PLUS_ONE_PROBLEM=<id> \
   VERIFICATION_ID=<id> python3 scripts/assistant/capture-dialogs.py
   ```
7. **Load** (10 virtual users, 20 paid messages):
   ```bash
   mkdir -p docs/ai-assistant/evidence
   k6 run -e BASE_URL=https://qopt.kulebiakin.com -e TOKEN_URL=$KC/realms/qopt/protocol/openid-connect/token \
     -e SCRIPTS_CLIENT_SECRET=$SECRET -e PROJECT_ID=<id> -e PROBLEM_ID=<id> -e PROBLEM_TYPE=FULL_SCAN \
     --summary-export docs/ai-assistant/evidence/k6-assistant-summary.json scripts/testing/load/assistant.js
   ```
8. **Screenshots.** In the browser: the dashboard `https://qopt-grafana.kulebiakin.com/d/qopt-assistant` for the time
   range of the run, and the chat panel in the SPA; save both in `docs/ai-assistant/evidence/`.
   `scripts/testing/load/grafana-screenshot.cjs` cannot be used as it is: it opens only the dashboard
   `qopt-service-overview`.
9. **Forced failure** (optional 15th case; two more redeployments, about 3 minutes without service each). Set both
   base URLs to an unreachable address, redeploy, run
   `python3 scripts/assistant/capture-dialogs.py incorrect-08-forced-failure` with the variables of step 6, restore
   the URLs, redeploy.
10. **Write down.** Fill the results table of [08-benchmarks.md](08-benchmarks.md); in
    [dialogs/README.md](dialogs/README.md) record the date, the models and `promptVersion`; move the rows of
    [09-evidence.md](09-evidence.md) to "Captured"; update the states above and in [05](05-limitations.md); restore
    the limits of step 4.
11. **Send.** Give the expert the demo account on https://qopt.kulebiakin.com ([demo-account.md](../demo-account.md),
    refresh the dates first), then send the letter with the links to the
    repository, this README and the application.
