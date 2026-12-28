# ADR 0087: Held connections and repeated rows are measured by the collector

- Status: accepted
- Date: 2026-12-26
- Amended by: ADR 0098

## Context
Two defects of background work leave no trace in single statements: a transaction that waits for another service, and a
job whose query returns the same rows in every run. Each statement looks fast and normal.

## Options
| Question | Chosen | Rejected |
|---|---|---|
| How a remote call is seen | a connection is held and the database is idle; the call itself is only the probable cause, and the text says so | instrumenting HTTP clients: many libraries, more risk for the application |
| Whose SQL counts | any SQL of the request during the hold | SQL of that connection only: an inner transaction would look like a wait |
| How the same rows are recognised | the collector compares hashes in memory and sends one number | sending hashes: a hash of a short value can be guessed (NFR4) |
| Memory for the comparison | the 128 smallest hashes per result, whatever its size | all rows: no upper limit |
| Equal number of rows as the sign | - | rejected: a busy queue often returns the same number of other rows |

## Decision
| | Held connection | Repeated rows |
|---|---|---|
| Sent | `RequestEvent.connection`: held, in SQL, longest wait and its start; only for 0.1 s or more | `StatementEvent.rowsRepeated` |
| For | requests and named runs | `JOB` and `ACTIVITY` |
| Check | C19 `HELD_CONNECTION` | C20 `ROWS_READ_AGAIN` |
| Attached to | the statement before the longest wait | the statement that reads the rows |

Rules and thresholds: [check catalogue](../checks/README.md). Both give advice only. Storage: migration V40.

- Up to 128 different rows the comparison is exact, above that an estimate.
- Commit, rollback and fetching more rows of a streamed result count as time in the database.
- Cost, measured on PostgreSQL 18: about 0.1 µs per row of 5 columns for the comparison (jobs and activities only). For a
  transaction of 5 short statements the difference to the collector before is within the spread of the runs (about 300 µs
  of CPU in both).
- `qopt.count-rows=false` also turns the comparison off.

## Consequences
- Update the platform before the applications: an older ingest answers 400 to the new fields.
- Not seen: `OTHER` work (its end is unknown) and a connection given back on another thread.
- A job that reads reference data in every run is reported too; the advice names the cache.
- Each instance of an application compares only its own runs.
