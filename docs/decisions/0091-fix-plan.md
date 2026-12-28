# ADR 0091: Fix plan

- Status: accepted (owner approved the mockup and the name, project thread 2026-12-26)
- Date: 2026-12-26
- Amended by: ADR 0098
- Extends ADR 0063 (agents), ADR 0076 (response times)

## Context
A tester found it hard to follow a fix from the problem to the code: test, decision, change and result were on four
pages, and nothing told whether the change in the code had worked.

## Decision
One plan per project, shared by the team: chosen fixes and one next step for each.

| Part | Choice |
|---|---|
| Content | a suggestion, or the advice of a problem without one |
| Steps | Test → Accept → Change code → Check live; derived from verification, decision and requests, never stored |
| Test, decision | the existing verification and tech lead decision, one per fix |
| No test possible | (writes, settings, advice): goes straight to the code and is only checked live |
| Change code | a text for Claude Code, by hand, or a pull request (ADR 0092); an agent reads `get_fix_plan` and reports `mark_code_changed` |
| Check live | queries per request, for an index the time of the query, of requests after the change against those before |
| "Works live" | more than 10 % fewer executions of the query per request; for an index at least 20 % less time, from 5 executions |
| Not checked live | settings without an endpoint and a held connection (C19): they end as "In the code" |
| Storage | `fix_plan_item` (V41) |

## Alternatives
| Alternative | Why not |
|---|---|
| Test all fixes together | a verification replays one suggestion; a joint verdict would not say which fix helps |
| Status set by hand | says what somebody believes, not what the requests show |
| One plan per user | two people would change the same code |

## Consequences
- The live check is an observation, not a proof: other traffic changes the numbers too. The verdict stays with the
  replay (ADR 0006).
- It needs new requests after a restart of the application.
