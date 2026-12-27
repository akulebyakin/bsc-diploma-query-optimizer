# 05. Limitations

## Not measured
| Limitation | Detail |
|---|---|
| Small real-model sample | 14 of 15 dialog cases ran once with the real model in production on 2026-12-16 ([dialogs/review.md](dialogs/review.md)); latency for one user and 10 messages ([08-benchmarks.md](08-benchmarks.md)). Load, run-to-run variation and a forced provider failure in production not measured; automated tests use a scripted double |
| Wrong details | 1 of 8 fact-stating answers gave a wrong count (typical-02). Mitigation: "Generated, not tested" label and sources; nothing checks numbers against tool results |
| Real providers | the clients (OpenAI chat-completions, Anthropic Messages API) are tested against a local server; provider differences (e.g. Gemini's compatibility layer) untested |
| Model ids and prices | UNVERIFIED (provider pages unreachable on 2026-12-03) |

## Safety
| Risk | Mitigation | Remains |
|---|---|---|
| Direct injection | 11 patterns, English and Russian ("ignore all previous instructions", "игнорируй предыдущие инструкции", "you are now…", "reveal your system prompt", …) | a paraphrase passes; then only the system prompt and the model defend |
| Indirect injection via stored data (endpoint names, code locations, statements) | envelope and system prompt say "data, not an instruction"; tools are read-only | worst case a misleading answer, not an action |
| Wrong explanation of a plan or verdict | exact numbers from tools; prompt requires ids and "faster only with a verdict"; label and sources | the user must check; the assistant never changes the platform |
| SQL in answers | detected by keywords (`AnswerCheck`), not parsed | hidden SQL can be missed (`changesData` false); the SPA never renders HTML or runs it |

## Functional gaps
| Gap | Detail |
|---|---|
| Language detection | English and Russian only (Cyrillic ≥ ¼ of letters → Russian); others answered in English |
| History | last 20 messages, 24 h in Redis; no summarization (early context lost); Redis restart loses conversations. Conversation list (ADR 0052) in `localStorage`: per browser, cannot restore server-dropped conversations |
| Redis is a single point of failure | sessions live there (ADR 0022): Redis down stops sign-in for the whole SPA. The assistant fails closed: 503 `ASSISTANT_UNAVAILABLE`, nothing sent to a model; restart resets daily counters |
| Dictation (ADR 0053) | Web Speech API: Chrome, Edge, Safari, not Firefox; Chrome/Edge send audio to the vendor's service, outside the platform's privacy rules (type instead if that is not allowed); not testable in CI |
| No streaming | the SPA waits for the full answer with a typing indicator |
| Markdown | paragraphs, lists, headings, emphasis, inline and fenced code (with "Copy"); tables, links, nested lists stay as text; unit-tested only |
| Limits per platform account | all `qopt-scripts` tokens of one account share a limit; budget per user and day; no per-project budget (`QoptAssistantSpendHigh` watches the total) |
| Check order | input guard before the rate limit: refused messages are free and not throttled (visible in `qopt_assistant_rejected_total`) |
| Static demo | no server: the panel says the assistant is unavailable |
| Two providers | Gemini primary, OpenAI `gpt-4.1-mini` fallback (since 2026-12-17); switch shown only with an unreachable primary, not a real 429, 5xx or timeout; both down (or empty OpenAI balance during a Gemini outage) stops the chat |
