# ADR 0105: Advice that fits the transaction, the mapping and the server

- Status: accepted (owner's request to fix the findings, 2026-12-28)
- Date: 2026-12-28
- Amends: ADR 0005 (generic plans), ADR 0064 (mapping checks), ADR 0085 (index advice), ADR 0087 and ADR 0098 (held
  connections, rows loaded by id)

## Context
The system test of 2026-12-28 (DEF-67 to DEF-82, [defect log](../testing/qa/06-defect-log.md)) confirmed most problems,
but some advice did not work: it ignored where a transaction ends, which side of an association holds the key, or what
the database has. The plan checks needed PostgreSQL 16.

## Options for a plan without values before PostgreSQL 16
| Criterion | A. `PREPARE`, `force_generic_plan`, `EXPLAIN EXECUTE` | B. Values made up from the statistics | C. As before: skipped, with a note |
|---|---|---|---|
| Same kind of plan as version 16 | yes | no, depends on the value | - |
| Versions | 12 to 15 | all | - |
| Work on the server | one prepared statement, removed at once | none | none |

## Decision
**Option A.** Partition pruning is off for it, since the values are `NULL`.

| Subject | Decision |
|---|---|
| Transaction | the collector numbers the transactions of a request (`StatementEvent.transaction`, V50). Repeated statements that each have their own get no batch fetching, `JOIN FETCH` or batch size; the text says that this can be on purpose. Two cases are no evidence (DEF-83): auto-commit, which gets no number, and Open Session in View, where one session lives through all transactions of the request |
| Filter with `OR` | the terms joined by `AND` are read, a term with `OR` is left out. If none is left, the finding says so and does not take the reason from the join |
| Enum compared as text | the comparison of two enum values is planned on the analysis database. If an implicit cast makes it ambiguous, the advice is `DROP CAST` and `NAMED_ENUM` in one release |
| Share of a value | values are never collected, so the finding shows the shares of the most common and the rarest value (`pg_stats`) and names a partial index for the case of a rare one |
| One-to-one without the key | the mapping report has `mappedBy`, the declared fetch type and the key column. This side cannot be batched or lazy: the advice is `JOIN FETCH` or `@EntityGraph` (new change type `ENTITY_GRAPH`) |
| Eager association | the column in the filter must be the key of the association; if several still fit, one problem names them |
| Constant condition | the collector keeps `1=0` and `1=1` |
| Writes one by one | batch size only for statements of entities, first for one session if only one place has the problem |
| Held connection | one problem per endpoint with its places. Locked rows are a fact and change the advice |
| Errors of Temporal activities | qopt removes its own frames from the stack trace, so that the error keeps its size |
| Problem of the schema or of a setting | no place in code |

## Consequences
- Deploy the platform before the new collector: an older ingest rejects the new fields.
- Code that reads with auto-commit and without a shared session still gets the usual advice for an N+1.
- With an older collector the transaction, the side of a one-to-one and the constant condition stay unknown, and the
  advice is the one from before.
- A copy restored from a snapshot still runs on PostgreSQL 16 to 18; versions 12 to 15 are for an own analysis database.
- Of the held connection problems of an endpoint one continues under the new key (V50); the others are no longer found.
- A fast call inside a transaction stays unseen; recording it is
  [#497](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/497).
