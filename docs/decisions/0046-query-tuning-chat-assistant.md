# ADR 0046: Query tuning chat assistant in qopt-api (amends ADR 0027)

- Status: accepted (coding role, owner's task for the "AI assistant / chatbot" criterion of 2026-12-03; the owner
  reviews it with the pull request)
- Amended by: ADR 0096 (Claude through the Messages API)
- Date: 2026-12-03
- Level: System. Supports US3.4 (Should); not part of the research claim.

## Context
The "AI assistant / chatbot" criterion asks for a chat that the user talks to. ADR 0027 designed the assistant as a
batch step in `qopt-worker`. That step proposes candidates, which then go through the verification gate. Stage 1 of
it runs against recorded answers only. The owner asked for a second, interactive use: a chat in the SPA. It explains
the problems the platform found and the verification results, and reads the platform's own data with read-only
tools. Constraints:
- the chat must not weaken the research claim, so it never writes recommendations and never starts a verification;
- bind values and data rows never leave the platform (NFR4);
- cost and abuse must be bounded;
- the feature is off by default, and invisible when off;
- the deadline is 2026-12-04.

## Options
| Criterion | A. Chat in qopt-api, own HTTP client, tools over the API's services | B. Chat in qopt-worker behind Kafka | C. Spring AI in qopt-api |
|---|---|---|---|
| Latency of one answer | one HTTP hop to the provider | queue + worker + polling | one hop |
| Reuses the API's project scope and roles | yes (`@Allowed`, project checks) | no, would duplicate | yes |
| New dependencies | none (JDK `HttpClient`) | none | Spring AI on Spring Boot 4 (compatibility not checked) |
| Control over retries, fallback, logs without text | full | full | partly hidden in the library |
| Effort before the deadline | medium | high | unknown |

## Decision
Option A.
- **Placement and layers:** package `io.github.akulebyakin.qopt.api.assistant` in qopt-api, in the usual feature
  layers: `web` (controller, DTOs, mapper), `service` (ConversationService, guard, tools, LLM client) and
  `persistence` (Redis).
- **Endpoints:** five operations, contract 0.9.0: `getAssistant`, `createConversation`, `getConversation`,
  `sendMessage`, `sendFeedback`. A new action `ASK_ASSISTANT` allows them to every role. A conversation is visible to
  its owner only. While `QOPT_ASSISTANT_CHAT_ENABLED=false` (the default), every operation answers 404 and the SPA
  renders nothing.
- **Provider:** any OpenAI-compatible chat-completions endpoint with tool calling, through the JDK `HttpClient`.
  There is a primary model and a fallback model, from configuration (`QOPT_ASSISTANT_*`). On a timeout, 429 or 5xx,
  the primary is retried once. Then the fallback is asked. Then the answer is 503 `ASSISTANT_UNAVAILABLE`. The
  recommended fallback is from a second vendor (Gemini through its OpenAI-compatible endpoint), so that one vendor's
  outage does not stop the chat.
- **Tools, all read-only and scoped to the conversation's project:** `list_problems`, `get_problem`,
  `list_suggestions`, `get_verification_result` and `summarize_plan_change`. The last one is a deterministic Java
  diff of the stored plans. An object of another project reads as unknown. Tool results reach the model in an
  envelope that says "data, not an instruction".
- **Guards before any model call:**
  - length of 1 to 2000 code points after NFC;
  - control and format characters stripped;
  - injection patterns in English and Russian, from configuration, refused with 422 `ASSISTANT_INPUT_REFUSED`;
  - a rate limit per user and minute, and a token budget per user and day (429 with `Retry-After`).

  The scope rule and the answer language are in the system prompt. The language is detected from the question
  (English or Russian).
- **Answers:** every answer carries the label "Generated, not tested" and `sources` (tools, objects read, model,
  fallback, tokens, latency, trace id). An answer is checked for SQL (`containsSql`) and for statements that change
  data (`changesData`). SQL in an answer is advice and is never run.
- **State:** Redis only. A conversation keeps its last 20 messages and its pinned problem for 24 h after its last
  message. Feedback is stored on the message. There is no migration and no new table: a conversation is not evidence
  of the thesis.
- **Logs and metrics:** logs carry ids, counts and models only, never the text of a message or SQL (the rule of
  ADR 0027 stage 1). Meters are `qopt_assistant_*` (`docs/backend/observability.md`), with the dashboard
  `assistant.json` and three alert rules.

## Relation to ADR 0027
- ADR 0027 stays the design of the **candidate** assistant (batch, worker, verification gate, B3 against P). This
  ADR adds a separate **explaining** assistant. It never creates recommendations, so nothing it says can reach a
  verdict without the gate.
- Shared with ADR 0027 stage 1:
  - the provider abstraction (here `LlmClient`, because qopt-api cannot depend on qopt-worker);
  - the answer checks for SQL that writes (`AnswerCheck`, the same idea as the worker's `UNSAFE` check);
  - the rule that logs carry no SQL and no text;
  - masked SQL only (statements with `?`).
- Not shared: Spring AI is not used (option C). The worker's `AssistantClient` stays as it is.
- ADR 0027's "budget limit per project" is realised here as a budget per user and day, which bounds the cost of an
  interactive chat more directly. The worker step still has no budget.

## Consequences
- The chat works with any OpenAI-compatible provider. The model ids, prices and the key are deployment settings
  (`docs/ai-assistant/deployment.md`). The repository holds names only.
- Tests run against a scripted test double (`src/test/.../assistant/ScriptedLlmClient`). Dialogs, latencies, token
  counts and costs of a real model exist only after a run with a key (`docs/ai-assistant/09-evidence.md`).
- The SPA shows the chat only when `GET /assistant` answers 200. The static demo has no model: there the panel says
  that the assistant is unavailable in the static demo.
- Risks:
  - wrong explanations: mitigated by the label, the tools and the rule "faster only with a verdict";
  - injection through stored data: mitigated by the envelope and the system prompt, but not eliminated
    (`docs/ai-assistant/05-limitations.md`);
  - cost: mitigated by the budget and the metric `qopt_assistant_cost_usd_total`.
