# ADR 0029: The statement fingerprint is part of the shared data contract

- Status: accepted (coding role on the owner's instruction for step B11, relayed by the coordinating session,
  2026-11-25; the owner reviews it after the fact)
- Date: 2026-11-25
- Amends: ADR 0017 ("`qopt-service-commons` ... no business logic") for this one function; ADR 0028 (its option B is
  now taken for the services, not for the migration)

## Context
`qopt-ingest` computes the fingerprint of every statement when it stores it (`query_fingerprint.fingerprint`, US2.1).
The analysis of `qopt-worker` groups statements by that stored value and computes the same fingerprint again for
SQL it derives (the parent statement of an N+1 fix, `AnalysisRepository`). Both must give the same value for the same
text; otherwise statements would fall into different groups and a fix would point to no fingerprint. Before step B11
each service had its own copy of the function (`StatementFingerprints` in `qopt-ingest`, `Fingerprints` in
`qopt-worker`), and `IngestFingerprintTest` in `qopt-platform` compared the two. Removing `qopt-platform` removes
that test, so the copies could drift apart unnoticed.

## Options
| Criterion | A. Keep two copies, move the comparison test | B. One implementation in `qopt-service-commons` | C. Ingest depends on the worker (or the reverse) |
|---|---|---|---|
| Same value in both services | Only while a test compares them | By construction | By construction |
| Service independence (ADR 0017) | Yes | Yes, both depend only on the contract module | No: one service on the class path of the other |
| Business logic in commons | No | One pure function of about 30 lines (whitespace, case outside quotes, IN lists, SHA-256) | No |
| Where would a comparison test live | In a module that depends on both services, which does not exist after B11 | Not needed | Not needed |

## Decision
Option B. `io.github.akulebyakin.qopt.commons.workload.StatementFingerprint` (`normalize`, `of`, `sha256`) is the only
implementation. The fingerprint is part of the data contract between ingest and the analysis, in the same way as
the event records and the reference codes in the same module: it defines the meaning of a stored column, not a
decision of one service. `qopt-worker`'s `Fingerprints` keeps only the SQL rewriting the analysis needs for planning
(placeholders, positional parameters, query detection).

The migration `V7_1__normalize_workload_data` keeps its frozen copy (ADR 0028): an applied migration must compute
what it computed when it ran. `V7_1FingerprintTest` (property-based, fixed seed) moved from `qopt-platform` to
`qopt-migrate` and now compares the frozen copy with `StatementFingerprint`; `qopt-migrate` has
`qopt-service-commons` on its test class path only.

## Consequences
- The unit tests (`StatementFingerprintTest`, including the regression test for an IN list of 50,000 placeholders)
  live in `qopt-service-commons`; the property tests of the fingerprint stay in `qopt-worker`
  (`FingerprintsPropertiesTest`), where the analysis relies on them, and call the shared class.
- `IngestFingerprintTest` is not needed any more and was deleted with `qopt-platform`: with one implementation there
  is nothing to compare.
- A change of the fingerprint rule changes both services at once and makes `V7_1FingerprintTest` fail; as ADR 0028
  says, such a change needs a migration that recomputes stored fingerprints.
- `qopt-service-commons` now holds one function that is not a pure data declaration; any further logic there needs
  its own ADR.
