# 05. Limitations

## Not measured
- **No run with a real model.** Answer quality, refusal behaviour for off-topic and "drop the table" requests, the
  language of answers, latency, tokens and cost of a real model are unknown. Everything automated uses a scripted test
  double. A real run is described in [09-evidence.md](09-evidence.md).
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
- **Does not answer in production.** Since 2026-12-07 the chat runs on one provider (Gemini) with no fallback. The
  model call that follows a tool result is refused with HTTP 400 until the client fix is deployed
  ([deployment.md](deployment.md)). The fix is covered by a unit test only, not by a dialog with the real model.
