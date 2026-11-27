# ADR 0032: Refuse verification of data-changing statements on the server

- Status: accepted
- Date: 2026-11-27

## Context
The replay runs read queries only (ADR 0005). A suggestion whose statement is not a SELECT or WITH query carries
`changesData = true`, and the web interface disables "Verify" for it (I-06, `docs/ux/ux-specification.md`). The server
did not check the flag: a client with a bearer token could still queue such a job through
`POST /api/v1/suggestions/{suggestionId}/verifications`. What the worker then did was not part of the contract (the
index job refuses non-index suggestions, but nothing guaranteed a refusal for a write statement). The gap was listed
under "Known gaps" in `docs/api/strategy.md`.

## Options
| Criterion | A: new code `STATEMENT_CHANGES_DATA` (422) | B: `VALIDATION_FAILED` (422) | C: leave it to the worker (REFUSED) |
|---|---|---|---|
| Client can tell the cause apart | yes | no; there is no request field to blame | only after polling |
| Job row and event for a request that can never succeed | none | none | yes |
| Contract change | one enum value (ADR 0021: file, mock, server together) | none | none, but behaviour stays undocumented |
| Fits existing codes | like `NO_SNAPSHOT`, `NO_WORKLOAD` (state, not field) | field errors only | - |

## Decision
Option A. `startVerification` checks, right after the suggestion is found and before the database copy and workload
checks, that its statement is a read query, with the same rule that sets `changesData`
(`ProblemTexts.isReadQuery` on the recommendation's `before_sql`). Otherwise it answers 422 with code
`STATEMENT_CHANGES_DATA`; no job row and no `VerificationRequested` event are written.

## Consequences
- The rule of I-06 holds for every client, not only the web interface; the contract states it.
- One more `ErrorCode` value; the web interface needs no text for it because it never sends such a request (it falls
  back to the generic error message if it does).
- Verifying write statements later (e.g. inside a rolled-back transaction) means removing this check and the code in a
  new ADR.
