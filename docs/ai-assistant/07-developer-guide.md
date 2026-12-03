# 07. Developer guide

## Code map
| Path | What |
|---|---|
| `qopt-api/.../api/assistant/web/` | `AssistantController` (5 operations, `@Allowed(Action.ASK_ASSISTANT)`), DTO records, `AssistantMapper` |
| `.../assistant/service/ConversationService` | create, read, send (guard → limits → tool loop → checks → store), feedback |
| `.../assistant/service/AssistantConfiguration`, `AssistantProperties` | beans; `qopt.assistant.chat.*` bound from `QOPT_ASSISTANT_*` |
| `.../assistant/service/PromptLibrary` | system prompt and templates from `src/main/resources/assistant/` |
| `.../assistant/service/guard/` | `InputGuard`, `LanguageDetector`, `AnswerCheck` |
| `.../assistant/service/llm/` | `LlmClient`, `OpenAiCompatibleClient`, `ModelRouter` (retry, fallback), message types |
| `.../assistant/service/tool/` | the five tools, `ProjectScope`, `PlanDiff`, `VerificationReader` |
| `.../assistant/service/UsageLimits`, `AssistantMetrics` | rate limit and budget; meters |
| `.../assistant/persistence/` | `ConversationStore`, `UsageCounters` (Redis) |
| `qopt-api/src/test/.../assistant/` | `ScriptedLlmClient`, `ScriptedModels` (test double), unit tests, `AssistantApiIT`, `PromptDocumentationTest` |
| `qopt-web/src/features/ask-assistant/` | hooks, `AskAssistantButton`, `AssistantPanel`, messages; tests |
| `qopt-web/e2e/assistant.spec.ts` | static demo + stubbed chat flow, axe |

## Run the tests
```bash
./mvnw -B -ntp -pl qopt-service-commons,qopt-api verify
```
```bash
cd qopt-web && npm run verify
```
```bash
bash scripts/ci/check-observability.sh
```

## The test double
`ScriptedLlmClient` (test sources only) stands in for a model. It plans tool calls from the question with fixed rules
and writes an answer that starts with `Scripted test answer (no language model):`. It also lists the tools it read.
It can be told to fail with a given kind (timeout, 429, 5xx). It is never on the main class path, and no product code
contains a canned answer. `ScriptedModels` replaces the `ModelRouter` bean in `AssistantApiIT` and `ApiExamplesIT`.

## Run it locally with a real model
1. Start the stack as usual (`docs/backend/` / `README.md`).
2. Set in `.env` (never commit it):
   ```
   QOPT_ASSISTANT_CHAT_ENABLED=true
   QOPT_ASSISTANT_BASE_URL=https://api.openai.com/v1
   QOPT_ASSISTANT_MODEL=<model id from the provider page>
   QOPT_ASSISTANT_API_KEY=<key>
   QOPT_ASSISTANT_REASONING_EFFORT=low
   ```
   and optionally the `QOPT_ASSISTANT_FALLBACK_*` variables ([deployment.md](deployment.md)).
3. Open a problem in the SPA and click **Explain with AI assistant**.

Start-up fails when the assistant is on but the primary model is not configured. The key is masked in
`AssistantProperties.toString()` and never logged.

## Add a tool
1. Implement `AssistantTool`:
   - `spec()`: name, description and a JSON schema with `additionalProperties: false`;
   - `call(ToolContext, JsonNode)`: return a `ToolResult` with `refs`.
2. Read data only through the existing services, and pass every id through `ProjectScope`.
3. Register it in `AssistantConfiguration`. `AssistantMetrics` pre-registers its counter.
4. Add a rule to `ScriptedLlmClient` if a test should call it, and a test in `ConversationServiceTest`.
5. Mention it in [02-architecture.md](02-architecture.md) and in the dashboard description if needed.

## Change a prompt
Edit the file in `src/main/resources/assistant/` **and** the block in [03-prompts.md](03-prompts.md).
`PromptDocumentationTest` fails otherwise. `promptVersion` changes with every edit; record it with the dialogs you
capture.

## Rules
- **Logs** carry ids, counts, models, tools and reasons only, never the text of a message or SQL.
  `ConversationServiceTest.logsNeverContainMessageTextOrSql` checks this.
- **Keys** come from the environment only. The repository holds variable names (`.env.example`). Run gitleaks before
  a push.
- **New meters** follow `docs/backend/observability.md` section 2.1: pre-register the series, use no text in tags.
- **Contract changes** go into `docs/api/openapi.yaml` and `CHANGELOG.md`, and are re-recorded with
  `-Dqopt.examples.record=true -Dit.test=ApiExamplesIT`. Restore the unrelated example files whose only changes are
  volatile values.
