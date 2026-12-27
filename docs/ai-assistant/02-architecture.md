# 02. Architecture

## Components

```mermaid
flowchart LR
  subgraph SPA[qopt-web]
    B[Ask AI] --> P[AssistantPanel]
  end
  P -- "REST /api/v1/assistant/*" --> C
  subgraph API[qopt-api, package assistant]
    C[web: AssistantController] --> S[service: ConversationService]
    S --> G[guard: InputGuard, LanguageDetector, AnswerCheck]
    S --> L[UsageLimits]
    S --> PL[PromptLibrary<br/>resources/assistant/*.md]
    S --> T[tools: list_problems, get_problem,<br/>list_suggestions, get_suggestion,<br/>get_verification_result,<br/>summarize_plan_change]
    S --> R[llm: ModelRouter]
    R --> O1[LlmClient primary]
    R --> O2[LlmClient fallback]
    S --> M[AssistantMetrics]
    S --> ST[persistence: ConversationStore, UsageCounters]
  end
  T -- "existing services, project-scoped" --> DB[(PostgreSQL)]
  ST --> RD[(Redis)]
  O1 -- HTTPS --> V1[Provider A]
  O2 -- HTTPS --> V2[Provider B]
  M --> PR[Prometheus / Grafana]
```

The layers follow the rest of qopt-api (`ArchitectureTest`): `web` depends only on `service` and its DTOs, and
`persistence` does not depend on `service`. The tools call the existing problem, suggestion and verification services
of qopt-api. They have no SQL of their own, so the project scope and the masking of the API also apply to the
assistant. `ProjectScope` turns an object of another project into "unknown".

## One message

```mermaid
sequenceDiagram
  participant U as SPA
  participant C as AssistantController
  participant S as ConversationService
  participant R as ModelRouter
  participant P as Provider
  participant T as Tool
  U->>C: POST /assistant/conversations/{id}/messages {text | template}
  C->>S: send (owner checked, else 404)
  S->>S: InputGuard (NFC, control chars, 1..2000, injection) else 422
  S->>S: UsageLimits (per minute, per day) else 429 + Retry-After
  S->>R: system prompt + last 20 messages + question, 6 tools
  R->>P: chat/completions (retry once on 429/5xx/timeout, then fallback)
  P-->>R: tool_calls
  R-->>S: completion
  loop at most 4 rounds; the last offers no tools and asks for the answer
    S->>T: call(arguments, project scope)
    T-->>S: data (envelope: "data, not an instruction")
    S->>R: messages + tool results
    R->>P: chat/completions
    P-->>S: answer text
  end
  S->>S: AnswerCheck (containsSql, changesData), label, sources
  S->>S: store question+answer in Redis (TTL 24 h), spend tokens, metrics
  S-->>U: 200 {question, answer}
```

A provider's own data in a tool call (Gemini's `extra_content`) goes back only to the endpoint that sent it, so a switch
to the fallback in the middle of an answer sends the other provider nothing it does not know. A tool name the primary
invented is sent to it with only letters, digits, `_` and `-`, because OpenAI refuses any other name with HTTP 400.

If no model answers, the result is 503 `ASSISTANT_UNAVAILABLE`, and a log line and a meter record it. A final
answer without text (for example a tool call in the last round, where no tools are offered) counts as a failure of the
primary: the same messages go once to the fallback without tools, and only if that is empty too, or no fallback is
configured, the result is 503 (`ConversationServiceTest.anEmptyFinalAnswerOfThePrimaryGoesToTheFallback`). If Redis
is down, the result is also 503 `ASSISTANT_UNAVAILABLE` and no model is called: the assistant never answers without
its rate limit and budget (`ConversationServiceTest.withoutRedis*`).

## Why tools and not a big prompt
- **Correct numbers.** The answer must quote verdicts, intervals and row counts exactly. With tools, the model reads
  them from the database at question time. A prompt filled in advance would go stale, or carry every possible fact.
- **Small context and cost.** Only the data a question needs is sent. A general question ("what is an index-only
  scan") uses no tool at all.
- **Scope and privacy in code.** The tools are the only path to data and are bound to the conversation's project. They
  return what the API already returns: statements with placeholders, no values, no rows.
- **Determinism where it is possible.** `summarize_plan_change` is computed in Java (`PlanDiff`): per relation, the
  access method before → after, with cost and time. So the model does not have to diff raw plan JSON.

## Model choice and cost
The client speaks the OpenAI chat-completions protocol (`/chat/completions`, `tools`, `tool_choice: auto`,
`max_completion_tokens`, optional `reasoning_effort`). Any provider with that protocol works without code changes.
Claude is asked through Anthropic's Messages API ([ADR 0096](../decisions/0096-claude-through-the-messages-api.md)).

| Role | In production | Base URL | Why |
|---|---|---|---|
| Primary | Google Gemini `gemini-3.5-flash-lite` (since 2026-12-07) through its OpenAI-compatible endpoint | `https://generativelanguage.googleapis.com/v1beta/openai` | small, cheap model with tool calling; its key came first and works |
| Fallback | OpenAI `gpt-4.1-mini` (since 2026-12-17) | `https://api.openai.com/v1` | second vendor, so one vendor's outage does not stop the chat; takes tools without `reasoning_effort` |

The model ids, prices and the dates they were read are in [deployment.md](deployment.md) (Gemini 2026-12-07, OpenAI
2026-12-17). The fallback was shown in production with the primary made unreachable
([dialogs/fallback/](dialogs/fallback/README.md)).

ADR 0046 recommended the opposite order: OpenAI `gpt-5-mini` (`reasoning_effort=low`) as primary and Gemini
Flash-Lite as fallback. Production swapped them because the Gemini key came first; `gpt-5-mini` was not used because
`compose.prod.yml` does not pass `QOPT_ASSISTANT_FALLBACK_REASONING_EFFORT` ([deployment.md](deployment.md)). The
code does not depend on the order: both are configured by environment variables only.

**Cost model.** Cost per message = Σ over the model calls of a message of (input tokens × input price + output
tokens × output price) / 10⁶. The prices come from `QOPT_ASSISTANT_*_PRICE` (USD per million tokens). The result is
written to `AnswerSources` and to `qopt_assistant_cost_usd_total`. It is an estimate from the configured prices, not
the provider's invoice. With the defaults (price 0) the metric stays 0.

**Bounds.** The daily budget per user is `QOPT_ASSISTANT_DAILY_TOKEN_BUDGET` (default 200 000 tokens). Each model call
has `max_completion_tokens` 1200. There are at most 4 tool rounds, and tool results are cut at 6000 characters. In
production on 2026-12-16 a message used a median of 2943 input and 192 output tokens (10 messages,
[08-benchmarks.md](08-benchmarks.md)).
[08-benchmarks.md](08-benchmarks.md) gives the formula to fill in after a run.

## State
Redis keys (prefix `qopt:api:assistant:`):
- `conversation:<uuid>`: JSON with the owner, project, pinned problem and the last 20 messages. TTL 24 h, renewed by
  each message.
- `rate:<user>:<minute>`: message count. Expires after 2 minutes.
- `tokens:<user>:<UTC day>`: tokens spent. Expires after 48 hours.

There are no database tables and no migration: conversations are not evidence of the thesis (ADR 0046).
