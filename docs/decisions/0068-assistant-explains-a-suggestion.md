# ADR 0068: The assistant explains a suggestion

- Status: accepted (asked for by the owner in the project thread, 2026-12-22)
- Date: 2026-12-22
- Extends ADR 0046 (query tuning assistant) and ADR 0051 (entry points)

## Context
The assistant explained problems only. A suggestion shows its change (DDL, mapping, statement) but not in plain words
what it does, why it helps and what it can cost.

## Options
| Criterion | A. Typed question from the SPA | B. Prepared question + tool `get_suggestion` | C. Stored explanation per suggestion |
|---|---|---|---|
| Knows which suggestion is meant | by title only | by id | yes |
| Sees the whole change (diff, expected effect) | no (`get_problem` has one line) | yes | yes |
| Cost | per click | per click | per suggestion, also unread ones |
| Change | SPA | SPA, one enum value and member, one tool | table, worker, migration |

## Decision
B.

| Part | Choice |
|---|---|
| Prepared question | `EXPLAIN_SUGGESTION` with `suggestionId`: what changes and where, why it helps, what it can cost, last verdict or "not measured yet" |
| Tool | `get_suggestion` of the agents (ADR 0063) moves to the assistant's read-only tools; one implementation for both |
| Entry points | **Explain** on the suggestion card, in the Suggestions list and on Verify suggestion |
| Conversation | the one of the suggestion's problem (ADR 0052), so follow-up questions keep the context |

## Consequences
- The label "Generated, not tested" and the rule "faster only with a verdict" apply unchanged.
- One more tool definition is sent with every message.
