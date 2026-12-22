# ADR 0071: More suggestions can be replayed

- Status: accepted (owner's choice "reliability of the verification", 2026-12-22)
- Date: 2026-12-22
- Amends: ADR 0004 (what the collector masks), ADR 0029 (fingerprint text), ADR 0033 (new ORM change type), ADR 0035
  (parent statement, parent key, grouped batch)

## Context
In the evaluation of 2026-12-21, 8 of 20 suggestions got no measurement:

| Cause | Suggestions |
|---|---|
| The collector masked a constant of the statement (`limit 20`, `exists (select 1 ...)`): a placeholder without a parameter | 5 |
| The page's `count(*)` or a sibling load was taken for the parent statement, which returns no ids | 2 |
| The child is an aggregate (`count(*)` per parent): `@BatchSize` does not apply and returns other rows | 1 |

A fourth defect was hidden because the replay did not fail: for a to-one load (`visits` to `pets.id`) the replay read
the primary key of `visits` as pet ids instead of `visits.pet_id`.

## Decision
| Part | Before | Now |
|---|---|---|
| Collector | Every literal becomes `?` | A plain integer of at most 9 digits directly after `LIMIT`, `OFFSET`, `FETCH FIRST/NEXT`, and the `1` of `EXISTS (SELECT 1`, are kept |
| Fingerprint | | Writes both as `?` again: page sizes do not split a group, stored texts keep their fingerprint |
| Parent statement | Nearest other statement | Nearest statement that returns rows; with a schema, the one on the table the foreign key references |
| Parent key, to-one load | Primary key of the parent table | Foreign key column of the parent table; refused if there is not exactly one |
| Aggregate child | `@BatchSize`, `JOIN FETCH` | One query with `GROUP BY` (`GROUP_BY_QUERY`), replayed against the single queries |

## Consequences
- NFR4 holds: a row count and the constant `1` are part of the statement text, not values of the user. Longer digit
  runs, decimals, expressions and strings are masked as before. A bound parameter never sends its value.
- No migration: texts stored before contain no such numbers, so the frozen fingerprint of `V7_1` still agrees.
- An application needs the new starter version; statements of older ones stay not replayable.
- For a grouped batch the replay checks that both variants use the same ids and that the batch returns no more rows; an
  id without rows has no group. The application must treat a missing group as 0.
- Verdicts of to-one suggestions measured before this change used wrong ids and must be measured again.
