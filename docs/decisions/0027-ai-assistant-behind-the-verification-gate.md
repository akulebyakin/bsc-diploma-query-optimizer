# ADR 0027: AI assistant behind the verification gate

- Status: accepted (design, owner, 2026-11-25); implementation after the back-end review (2026-12-10)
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
