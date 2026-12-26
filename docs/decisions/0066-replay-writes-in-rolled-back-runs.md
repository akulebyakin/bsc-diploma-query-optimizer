# ADR 0066: Replay writes in rolled-back runs (method W)

- Status: accepted (owner's go in the project thread, 2026-12-21: "давай" to the order S, then T, then W)
- Date: 2026-12-21
- Amends: ADR 0032 (one exception to the refusal)

## Context
C05 "write one by one" (`docs/checks/README.md`) finds a request that sends many single-row INSERTs. The advice
(`hibernate.jdbc.batch_size`, no IDENTITY ids) could not be verified: replay runs SELECT only (ADR 0005) and the
server refuses a data-changing statement (ADR 0032). The JDBC run executor rolls back every run, and since the
security review runs are read-only transactions.

## Options
| Criterion | A. Keep advice only | B. Replay the INSERTs in rolled-back runs on the copy | C. Wait for the next trace (T, ADR 0065) |
|---|---|---|---|
| Result before the fix is deployed | no | yes | no |
| Touches the copy's data | no | no (every run rolled back) | no |
| Needs parameter values | - | yes: copied from existing rows of the table | - |
| Covers UPDATE/DELETE | - | no (rows to change differ per run) | yes |

## Decision
B, for single-row INSERTs with one placeholder per column only (`InsertShape`). New suggestion kind `BATCH_WRITE`
(V30 `batch_write_recommendation.batch_rows`).

```mermaid
flowchart LR
    C05[C05 finding: N single INSERTs] --> S[suggestion BATCH_WRITE, rows = N]
    S --> R[rows: select cols from table limit N]
    R --> B[before: N executeUpdate]
    R --> A[after: one executeBatch]
    B & A --> V[verdict as for any replay; every run rolled back]
```

| Rule | Value |
|---|---|
| Rows | the first N rows of the table on the copy, repeated when it has fewer; none: refused |
| Unique whole numbers | an id from a sequence gets the next free values (2026-12-26); before that such an INSERT was always refused |
| Statements counted | before N, after 1 (a batch is one round trip) |
| Transaction | read-write and rolled back for this workload only; every other replay stays read-only (security review 2026-12-21) |
| `changesData` / `STATEMENT_CHANGES_DATA` | false / not raised for `BATCH_WRITE`; unchanged for other kinds |
| Not replayed | UPDATE, DELETE, multi-row INSERT, INSERT with expressions: advice stays, `no_suggestion_reason` says why |

## Consequences
| | |
|---|---|
| Easier | C05 gets a measured verdict before the change is deployed |
| Cost | one table, one recommendation kind; clients with an exhaustive switch over `SuggestionKind` add a label |
| Risk | other unique values (text, UUID) copied from existing rows make the INSERT fail; the run then fails with the database message |
| Not covered | C06, C09, C18 (still T only) |
