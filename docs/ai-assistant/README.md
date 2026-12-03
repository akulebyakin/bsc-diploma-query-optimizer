# Query tuning assistant (AI assistant / chatbot criterion)

A chat in the SPA that explains, in English or Russian, the problems the platform found and the verification
results. It reads the platform's own data with five read-only tools. It is off by default
(`QOPT_ASSISTANT_CHAT_ENABLED=false`). While it is off, the API answers 404 and the SPA shows nothing. Decision:
[ADR 0046](../decisions/0046-query-tuning-chat-assistant.md), which amends [ADR 0027](../decisions/0027-ai-assistant-behind-the-verification-gate.md).

**State on 2026-12-03:**
- The assistant is built and tested against a scripted test double of the model (`src/test` only).
- It has **not** been run against a real language model yet: no provider key was available in the build environment,
  and the provider hosts were not reachable from it.
- Therefore every dialog with a model, every latency, token count and cost of a real model, and the Grafana
  screenshot after a real run are **not captured: no key** (see [09-evidence.md](09-evidence.md)).
- The deployment on diploma-prod-1 is pending.

| Criterion (task of 2026-12-03) | Where implemented | How to verify | State |
|---|---|---|---|
| Chat back end: controller → ConversationService → LlmClient | `qopt-api/.../api/assistant/{web,service,persistence}` | `./mvnw -B -ntp -pl qopt-api verify` (`AssistantApiIT`, `ConversationServiceTest`, `ArchitectureTest`) | done |
| OpenAI-compatible chat completions with tool calling, JDK HttpClient | `service/llm/OpenAiCompatibleClient` | `OpenAiCompatibleClientTest` (local HTTP server) | done; not run against a real provider |
| Primary and fallback model from config; one retry on 429/5xx/timeout, then the fallback, then 503 | `service/llm/ModelRouter`, `AssistantProperties` | `ModelRouterTest`, `AssistantApiIT.fallsBackAndThenAnswers503` | done |
| Fallback from a second vendor | configuration only (`QOPT_ASSISTANT_FALLBACK_*`), [deployment.md](deployment.md) | needs keys of both vendors | built, not run with real vendors |
| 5 tools: list_problems, get_problem, list_suggestions, get_verification_result, summarize_plan_change | `service/tool/*` (plan diff `PlanDiff`) | `PlanDiffTest`, `AssistantApiIT` (tools read the real database of the test) | done |
| Input guard: 1–2000 characters, NFC, control characters, EN/RU injection patterns from config | `service/guard/InputGuard`, `application.yml` `qopt.assistant.chat.injection-patterns` | `InputGuardTest`, `AssistantApiIT.refusesBadInputBeforeAnyModel` | done |
| Scope guard, answer language | system prompt (Scope, Answer), `LanguageDetector` | [03-prompts.md](03-prompts.md); real behaviour needs a model | prompt done; behaviour not captured |
| `sources` and the label "Generated, not tested" on every answer; SQL is advice only | `AssistantViews`, `AnswerCheck`, SPA `AssistantPanel` | `AnswerCheckTest`, `AssistantPanel.test.tsx` | done |
| Redis history: TTL 24 h, last 20 messages, pinned problem kept | `persistence/ConversationStore` | `ConversationServiceTest.keepsHistory…` | done |
| Per-user rate limit (429 + Retry-After), daily token budget | `service/UsageLimits`, `persistence/UsageCounters` | `AssistantApiIT.limitsAUserAndTellsWhenToRetry`, `ConversationServiceTest` | done |
| 10+ concurrent users | `AssistantApiIT.servesTenConcurrentUsers` (scripted model); k6 `scripts/testing/load/assistant.js` | the IT in CI; k6 needs a key | IT done; k6 not run |
| Structured logs with ids only | `ConversationService` (log lines), `OpenAiCompatibleClient` (provider error type only) | `ConversationServiceTest.logsNeverContainMessageTextOrSql` | done |
| `Action.ASK_ASSISTANT`, role matrix | `security/Action`, UX spec 3.3, authentication guide | `ActionTest`, `MethodSecurityIT`, `RolesTableTest` | done |
| API contract 0.9.0, examples, changelog, Swagger | `docs/api/openapi.yaml`, `docs/api/examples/{getAssistant,…}`, `docs/api/CHANGELOG.md` | `OpenApiContractIT`, `ApiExamplesIT`, Spectral | done; examples come from the scripted model and say so |
| SPA: "Explain with AI assistant", chat panel preloaded with the problem, typing indicator, error with retry, new conversation, label, feedback, hidden when off | `qopt-web/src/features/ask-assistant`, `widgets/problem-details` | `npm run verify` (Vitest incl. Cyrillic, axe, Playwright `e2e/assistant.spec.ts`) | done |
| Static demo says "assistant unavailable in the static demo" | mock handlers answer 503, panel text | `e2e/assistant.spec.ts` (static demo) | done |
| System prompt + 3 templates, loaded from resources; doc matches file | `src/main/resources/assistant/` | `PromptDocumentationTest` | done |
| Metrics `qopt_assistant_*`, dashboard, alerts with promtool tests | `AssistantMetrics`, `deploy/grafana/dashboards/assistant.json`, `deploy/prometheus/alerts.yml` | `scripts/ci/check-observability.sh`, `AssistantMetricsTest` | done; Grafana screenshot after a real run not captured |
| 12+ real dialogs (6+ typical, 6+ incorrect) | `scripts/assistant/capture-dialogs.py`, [dialogs/](dialogs/) | run the script against a stack with a key | **not captured: no key** |
| Benchmarks p50/p95 (< 10 s), 10 concurrent users | [08-benchmarks.md](08-benchmarks.md), k6 script | k6 against a stack with a key | **not captured: no key** |
| Summarization of long conversations, SSE streaming | — | — | not done (cut order 3); history is trimmed to 20 messages instead |
| Deployment | [deployment.md](deployment.md), `deploy/compose.prod.yml`, `.env.example` | — | settings ready; not deployed |

## Documents
1. [Description](01-description.md): what it does and for whom.
2. [Architecture](02-architecture.md): components, sequence, model choice and cost, why tools.
3. [Prompts](03-prompts.md): the system prompt and templates verbatim.
4. [API](04-api.md): the five operations.
5. [Limitations](05-limitations.md).
6. [User guide](06-user-guide.md).
7. [Developer guide](07-developer-guide.md).
8. [Benchmarks](08-benchmarks.md).
9. [Evidence](09-evidence.md): what was captured and how to capture the rest.
10. [Deployment](deployment.md).
11. [Dialogs](dialogs/README.md).
