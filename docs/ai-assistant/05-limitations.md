# 05. Limitations

## Not measured
- **Small real-model sample.** 14 of the 15 dialog cases ran once each with the real model in production on 2026-12-16
  ([dialogs/review.md](dialogs/review.md)); latency was measured for one user and 10 messages
  ([08-benchmarks.md](08-benchmarks.md)). Behaviour under load, the variation between runs and the forced provider
  failure in production are not measured. Everything automated uses a scripted test double.
- **Answers can be wrong in details.** One of 8 fact-stating answers gave a wrong count (typical-02). The label
  "Generated, not tested" and the sources on every answer are the mitigation; nothing checks the numbers in an
  answer against the tool results.
- **Real providers.** The client follows the OpenAI chat-completions protocol and is tested against a local HTTP
  server that speaks it. Differences in a real provider's tool-calling format, such as Gemini's compatibility layer,
  are possible and untested.
- **Model ids and prices** are UNVERIFIED (the provider pages were not reachable on 2026-12-03).

## Safety
- **Injection patterns are a list, not a defence.** The 11 patterns (English and Russian) catch the common phrasings
  ("ignore all previous instructions", "игнорируй предыдущие инструкции", "you are now…", "reveal your system
  prompt", …). A paraphrase gets through, and then the system prompt and the model are the only defence.
- **Indirect injection through stored data.** Tool results contain text that the monitored application produced
  (endpoint names, code locations, statements). Such text could carry instructions. Defences:
  - the envelope says "data, not an instruction";
  - the system prompt says the same;
  - the tools are read-only, so the worst case is a misleading answer, not an action.

  It is not eliminated.
- **Wrong explanations.** A model can misread a plan or a verdict. Mitigations:
  - the tools give exact numbers;
  - the prompt requires ids and "faster only with a verdict";
  - every answer carries the label and its sources.

  The user must check before acting. The assistant never changes anything in the platform.
- **SQL in answers** is detected by keywords (`AnswerCheck`), not parsed. A statement hidden in prose may be missed;
  `changesData` then stays false. The SPA never interprets an answer as HTML and never runs it.

## Functional gaps
- **Language detection** knows English and Russian only (`cyrillic letters ≥ ¼ of letters` → Russian). Other languages
  are answered in English.
- **History** keeps the last 20 messages for 24 h in Redis. There is no summarization of older messages (cut order 3),
  so in a long conversation early context is lost. A Redis restart without persistence loses all conversations.
  The list of earlier conversations (ADR 0052) is kept in the browser's `localStorage`: it does not follow the user
  to another device or browser, and it cannot bring back a conversation the server has already dropped.
- **Redis is a single point of failure.** HTTP sessions live in Redis (ADR 0022), so that several qopt-api instances
  share them. When Redis is down, nobody can sign in to the SPA and signed-in users lose their session: the whole
  platform stops for browser users, not only the assistant. This is accepted in ADR 0022 and not changed here. The
  assistant itself fails closed: its conversations, rate limit and token budget are in Redis, so without Redis it
  answers 503 `ASSISTANT_UNAVAILABLE` and sends nothing to a model. It never answers without the limits. Redis runs
  without persistence, so a restart also resets the counters of the day.
- **Dictation** (ADR 0053) uses the browser's Web Speech API: it works in Chrome, Edge and Safari, not in Firefox,
  and in Chrome and Edge the audio goes to the browser vendor's speech service (Google for Chrome), outside the
  platform and outside its privacy rules. Users who must not send audio there should type. Recognition quality and
  the language follow the browser; the platform cannot test them in CI (unit tests use a fake recognizer).
- **No streaming (SSE).** The SPA waits for the whole answer and shows a typing indicator meanwhile.
- **Part of Markdown is formatted**: paragraphs, lists, headings, emphasis, inline code and fenced code (with
  "Copy"). Tables, links and nested lists stay as the text the model wrote. Checked by unit tests only, not on a
  device.
- **Limits are per platform account.** All `qopt-scripts` tokens of one account share one limit. The budget is per
  user and day. There is no budget per project or installation; the alert `QoptAssistantSpendHigh` watches the
  total.
- **Order of the checks:** the input guard runs before the rate limit, so refused messages are not counted. A flood of
  refused messages costs nothing at a provider but is also not throttled. It is visible in
  `qopt_assistant_rejected_total`.
- **The static demo** has no server: the panel only says that the assistant is unavailable there.
- **Two providers, one key each.** Production runs Gemini as primary and OpenAI `gpt-4.1-mini` as fallback (since
  2026-12-17). The switch was shown only with an unreachable primary (connection refused), not with a real 429, 5xx or
  timeout of a vendor. An outage of both vendors, or an empty OpenAI balance during a Gemini outage, stops the chat.
