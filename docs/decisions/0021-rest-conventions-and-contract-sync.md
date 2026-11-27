# ADR 0021: REST conventions and keeping the code and `openapi.yaml` in sync

- Status: accepted (owner, 2026-11-25); contract test scope amended by ADR 0031 (2026-11-27)
- Date: 2026-11-25
- Deciders: owner; architecture role
- Amends ADR 0011 (the draft contract becomes the implemented contract).

## Context
`docs/api/openapi.yaml` (OpenAPI 3.1, 26 operations) was written from the screens; the SPA and its mock follow it and
`npm run api:check` checks the generated client types. The back end implements none of it in the contract's shape.
The criterion penalises non-REST URLs and methods, wrong status codes, missing validation, unhandled exceptions and
missing API documentation. The draft has two action URLs: `POST /verifications/{id}/cancel` and
`POST /users/{id}/deactivate`.

## Options
| Criterion | A. Contract-first, generated spec compared with the file | B. Code-first (springdoc output is the contract) | C. Generate server interfaces from the file |
|---|---|---|---|
| SPA keeps one reviewed source | Yes | No, the file follows the code | Yes |
| Drift detected | By a test | Not applicable | By the compiler |
| Readability of controllers | Normal Spring code | Normal | Generated interfaces and models |
| Tooling | springdoc + openapi-diff | springdoc | OpenAPI Generator |

## Decision
Option A.
- `docs/api/openapi.yaml` stays the source; changes are made there first, then in the mock, the client and the server.
- springdoc publishes `/v3/api-docs` and Swagger UI; a test in `qopt-api` loads both documents and fails on any
  difference in paths, operations, parameters, request and response schemas or response codes (openapi-diff, Apache
  2.0).
- URLs are resources, methods carry the meaning:
  - `PATCH /verifications/{id}` with `{"status":"CANCELLED"}` replaces `/cancel` (only QUEUED can be cancelled; a
    RUNNING job gives 409 with code `VERIFICATION_NOT_CANCELLABLE`);
  - `PATCH /users/{id}` with `{"active":false}` replaces `/deactivate`;
  - `POST /suggestions/{id}/decision` stays (creates a decision);
  - `POST /projects/{id}/analyses` (202) and `GET /projects/{id}/analyses/latest` for experiment scripts;
  - `POST /session` and `DELETE /session` leave the contract (ADR 0019); `GET /session` stays.
- Versioning in the URI: `/api/v1`; additive changes stay in v1, a breaking change creates `/api/v2`.
- DTOs are records; mapping is hand-written and unit-tested; entities never leave the service layer.
- Validation: Bean Validation on bodies, path and query parameters; violations map to `fieldErrors` with the contract
  codes `REQUIRED`, `FORMAT`, `TOO_LONG`, `TOO_SHORT`, `OUT_OF_RANGE`.
- Errors: one `@RestControllerAdvice` returning `application/problem+json` (RFC 9457) with `code`, `fieldErrors`,
  `reference` (short trace ID) and the contract's extra fields; each `ErrorCode` enum value knows its HTTP status;
  500 responses carry no exception text; Spring's own errors (unsupported media type, method not allowed, missing
  parameter, unreadable body) are mapped to the same format.
- Pagination: `page` (from 0) and `size` (default 50, maximum 200) on problems, suggestions, verifications and users;
  stable order with the ID as tie breaker; the existing list envelopes gain a `page` object. Additive, so v1.

## Consequences
- The SPA, the mock and the server cannot drift without a failing test on one side.
- Contract changes touch three places (file, mock, server) in one pull request.
- Two SPA calls (cancel, deactivate) and the sign-in flow change.
