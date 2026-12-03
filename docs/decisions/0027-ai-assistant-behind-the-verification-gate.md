# ADR 0027: AI assistant behind the verification gate

- Status: accepted (design, owner, 2026-11-25); implementation after the back-end review (2026-12-10); amended by
  [ADR 0046](0046-query-tuning-chat-assistant.md) (an interactive explaining assistant in qopt-api, 2026-12-03)
- Date: 2026-11-25
- Deciders: owner; architecture role
- Level: Thesis. Implements US3.4 (Should) and baseline B3 (ADR 0003).

## Context
US3.4 asks for an assistant that explains why a statement is inefficient and proposes a rewrite. ADR 0003 uses LLM
recommendations without verification as baseline B3 and the same candidates with verification as part of the proposed
approach P. Risks: varying output and cost (R6), privacy (bind values must never leave the platform, NFR4), and wrong
rewrites that are faster because they return different rows. The platform has no source code of the target
application, only the code location (class, method, line).

## Options
| Criterion | A. Assistant proposes candidates; every candidate goes through replay | B. Assistant also detects problems | C. No assistant |
|---|---|---|---|
| Detection stays measurable (KPI1) | Yes, rules | No, varies with the model | Yes |
| Supports B3 vs P comparison | Yes | Yes | No |
| Risk of harmful advice reaching the user | Gate filters it | Higher | None |

## Decision
Option A.
- Input: masked SQL (placeholders only), the `EXPLAIN` plan from the analysis copy, DDL and indexes of the involved
  tables, the code location, the detector's finding. Never bind values; never data rows.
- Output: structured JSON (explanation; zero or more candidates of kind `CREATE_INDEX`, `QUERY_REWRITE`, or an ORM
  change described in text), validated against a schema; invalid output is discarded and logged.
- Candidates are stored as recommendations with `origin = 'ASSISTANT'` (the column exists) and pass the same
  verification as detector candidates.
- Safety checks before replay: a SQL parser accepts only a single `SELECT` or `CREATE INDEX`; for a rewrite, the replay
  compares an order-independent checksum of the result rows of before and after and refuses the candidate when they
  differ.
- ORM changes stay textual suggestions: without the application's source code there is no verified code patch.
- Provider through Spring AI (Apache 2.0), chosen by configuration: a hosted model with the key as a secret, or a local
  model. Off by default; temperature 0; model name and version, prompt hash and token counts stored with each answer;
  answers cached by prompt hash; a budget limit per project.

## Consequences
- The thesis can compare B3 (assistant output as is) with P (assistant output through the gate) on the same problems.
- A local model does not fit on the 8 GB VM next to the stack; the deployed demo uses a hosted model or keeps the
  assistant off.
- Result-equivalence checking is new work in `qopt-replay`.

## Amendment 2026-11-30: stage 1 against a recorded provider (task T3)
The owner asked for T3 to be built against a stub: no call to a hosted model, no key, no cost. Implemented in
`qopt-worker` (package `assistant`), migration V22:
- **Provider interface** `AssistantClient` and one provider, `recorded`: answers are files `<prompt sha256>.json`
  (`{"model", "inputTokens", "outputTokens", "answer"}`) in `qopt.assistant.answers-dir`. A prompt without a file
  has no answer. It does not imitate a model; it stands in for one in tests and demos and replays answers recorded
  from a real provider, so an experiment with them (B3 against P) can be repeated exactly. Spring AI and a hosted or
  local provider are not added yet; they implement the same interface.
- **Scope**: open full-scan problems after each analysis, largest share first, at most
  `qopt.assistant.max-problems-per-run` (default 5) per project and run, each prompt once (cache by prompt hash in
  `assistant_answer`). Off by default (`QOPT_ASSISTANT_ENABLED`). N+1 problems are not asked: their ORM change would
  stay text (see the decision above) and the detector already proposes the batch fix.
- **Prompt**: the statement with placeholders, the scanned table with its planner estimate, the scan filter, the
  advisor's no-suggestion reason (ADR 0040), the endpoint and the code location; no plan JSON (not stored by the
  analysis), no values, no rows. Versioned in the text, so its SHA-256 identifies the question.
- **Checks**: the answer must be `{"explanation", "candidates": [{"kind", "sql"}]}` with at most 3 candidates
  (`INVALID` otherwise); an index must be a single `CREATE INDEX` on the scanned table, a rewrite a single `SELECT`
  or `WITH` without writing keywords outside string literals (`UNSAFE` otherwise, the whole answer is then not used).
- **Storage**: every answer in `assistant_answer` (provider, model, prompt hash, token counts, outcome, raw answer);
  candidates as recommendations with `origin = 'ASSISTANT'`, status UNVERIFIED and a summary that starts with
  "Generated, unverified" (US3.4), linked in `assistant_recommendation`. An index with the DDL of an existing
  recommendation is that recommendation (ADR 0034) and keeps its origin.
- **Verification**: assistant indexes go through the same replay as the detector's. Rewrites are refused by the
  verification job until the result-equivalence check of this ADR exists in `qopt-replay` (not started).

Not yet: a real provider with its key as a secret, the budget in tokens, the result-equivalence check, and showing
the origin in the API and the web interface (the summary carries the label until then).
