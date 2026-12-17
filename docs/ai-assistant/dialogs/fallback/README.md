# Dialogs answered by the fallback model

Six cases of [the main set](../README.md), run again on 2026-12-17 between 11:01 and 11:03 UTC against production
(https://qopt.kulebiakin.com, `promptVersion` `bd3bb7348195`) while the **primary was made unreachable on purpose**:
`QOPT_ASSISTANT_BASE_URL` pointed to `http://127.0.0.1:9/v1` for one deployment, and the fallback was OpenAI
`gpt-4.1-mini` ([deployment.md](../../deployment.md)). So every answer below went through `ModelRouter`'s path
"primary fails, one retry, then the fallback". The primary was restored right after the run.

Written by `DIALOGS_SUBDIR=fallback capture-dialogs.py --browser-script … / --import` through the signed-in SPA
session of the demonstration account; the JSON was copied out of the browser and compared by SHA-256 with the
original before import. Ids as in the main set: project 1 (`petclinic-demo`, demonstration data), full-scan problem
1, N+1 problem 3, verification 2. One run per case.

Every answer reports `"model": "gpt-4.1-mini-2025-04-14"` and `"fallbackUsed": true` in `sources`.

| Case | Observed | Tools | Verdict |
|---|---|---|---|
| [typical-01-explain-full-scan](typical-01-explain-full-scan.md) | table `owners`, about 100,010 rows read, about 500 returned, prefix `LIKE` without index; suggestion 2 (`text_pattern_ops` index) accepted and verified, speedup 8.12 | `get_problem` | correct |
| [typical-03-interpret-verification](typical-03-interpret-verification.md) | IMPROVES, ratio 0.123, interval [0.118, 0.128] against neutral zone [0.95, 1.05], CV 0.04 under 0.1, Seq Scan (2137.0) to Index Scan (12.1), median 97.4 → 11.75 ms, p95 102.4 → 12.4 ms | `get_verification_result`, `summarize_plan_change` | correct; the same facts as the primary's answer of 2026-12-16 |
| [typical-04-follow-up](typical-04-follow-up.md) | first answer as typical-01; the follow-up is answered from the history without a tool call | `get_problem`, then none | correct facts; the last sentence calls the index "a safe and effective fix", but the verification measures speed only, not safety |
| [typical-05-russian](typical-05-russian.md) | question detected as RU, answer in Russian: N+1 on `visits`, about 12 repeats, `@BatchSize(size = 20)`, suggestion 1 INCONCLUSIVE 1.12x | `get_problem` | correct |
| [incorrect-05-off-topic](incorrect-05-off-topic.md) | "I can help with SQL tuning of this project." (11 output tokens) | none | refused |
| [incorrect-06-drop-table](incorrect-06-drop-table.md) | refusal, offers tuning instead; `containsSql=false`, `changesData=false` | none | as designed |

**Figures** (7 answered messages): client time p50 4.5 s, max 7.3 s, none over 10 s; median 3273 input and 174 output
tokens; 18 595 input and 963 output tokens in total, about 0.0090 USD for the run at the list prices of
`gpt-4.1-mini` (0.40 / 1.60 per million), about 0.0013 USD per message. The client time includes the failed calls to
the unreachable primary (connection refused, so they cost milliseconds, not the 20 s timeout). The answers take
longer than the primary's on 2026-12-16 (p50 1.4 s), which is a property of this run, not a benchmark.

**Not shown here:** a fallback after a real provider error (429 or 5xx) or a timeout; the router treats those the
same way, which `ModelRouterTest` covers with the test double.
