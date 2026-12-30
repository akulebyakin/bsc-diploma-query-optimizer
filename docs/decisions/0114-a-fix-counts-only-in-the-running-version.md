# ADR 0114: A fix counts only in the running version

- Status: accepted (requested by the owner on 2026-12-30, with [the mockup](https://claude.ai/artifact/6dEhxeqemSemPAqMhio4FE))
- Date: 2026-12-30

## Context
The live check (ADR 0107) counted all requests from the first start after the change, at most of one day. In our test
application a fix worked (12 inserts per request became 1) and was taken out again the next day. Nobody had looked in
between, so the check mixed both versions, showed "12 → 9.2" and kept the problem as fixed.

## Options
| Question | Chosen | Rejected |
|---|---|---|
| Which requests count | those after the latest start of the application | after the first start: mixes versions; a sliding day: the same for a day |
| A fix that worked and has no effect now | the problem is open again at once, with "The problem is back" and three numbers: before, after the fix, now | silence until an analysis finds it a day later; back into the plan by itself: the team decides that |
| How many requests take a fix back | 3 requests, or 20 executions where the time decides | one request: the first ones after a start are cold |
| Where the state lives | computed when the plan is read (`lostAt`, `now`) | a stored status: one more thing to keep right |

## Decision
- `restartedAt` is the latest start. The numbers of a fix that was seen to work stay as they were.
- Only an application that started again after the fix worked is measured again; one that reports no start stays as before.
- A later version with the fix makes the problem fixed again, without a click.
- V55 counts the stored numbers of mixed versions again, for the first version only.

## Consequences
- A restart empties the live check: it waits for new requests again.
- While two versions run side by side during a deployment, or tests report their mappings too, the check can be wrong
  until the next requests.
