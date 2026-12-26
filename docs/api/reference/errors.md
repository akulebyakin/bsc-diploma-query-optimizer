# Errors

Every error of the platform API is a Problem Details document ([RFC 9457](https://www.rfc-editor.org/rfc/rfc9457))
with the media type `application/problem+json` and a stable `code`. This page lists every code, what it means and how
a client recovers. The schema is `Problem` in [`openapi.yaml`](../openapi.yaml); real examples are in
[`examples/`](../examples/).

## 1. Structure
```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "code": "VERIFICATION_RUNNING",
  "detail": "a verification of the suggestion is active",
  "instance": "/api/v1/suggestions/2/verifications",
  "reference": "B8FE-B72A",
  "runningVerificationId": 6
}
```

| Member | Always | Meaning |
|---|---|---|
| `status` | yes | HTTP status, repeated in the body |
| `code` | yes | Stable error code (section 3). **Branch on this.** |
| `type`, `title` | yes | RFC 9457 members; `title` is the HTTP reason phrase |
| `instance` | usually | Path of the request |
| `reference` | usually | First eight digits of the trace id (`X-Trace-Id` header, server logs), e.g. `7F3A-21C9` |
| `detail` | sometimes | Short technical text for developers; may change, never shown to users |
| `fieldErrors` | with `VALIDATION_FAILED` | Invalid fields (section 2); left out when no single field is at fault |
| `runningVerificationId`, `currentStatus`, `decidedAt`, `decidedBy`, `projectName` | with their code | Context for recovery (section 3) |

The server never sends interface text: the web interface maps `code` to its own messages (UX specification,
section 5.11). A 500 never contains exception text.

## 2. Field errors
A 422 `VALIDATION_FAILED` lists the invalid fields. `field` is the path of a body property (`roles[0]`) or the name of
a path or query parameter (`size`, `projectId`).

| `fieldErrors[].code` | Meaning | Example |
|---|---|---|
| `REQUIRED` | Missing, `null` or blank | `{"name":" "}` on `registerProject` ([example](../examples/registerProject/422-blank-name.json)) |
| `FORMAT` | Wrong type, enum value or form; a path id that is not a number | `?status=open`, `/projects/abc` |
| `TOO_LONG` | Longer than the maximum length | `name` over 100 characters |
| `TOO_SHORT` | Shorter than the minimum length | a rejection reason under 10 characters ([example](../examples/decide/422-reason-too-short.json)) |
| `OUT_OF_RANGE` | Number outside its limits | `?size=500`, `repetitions: 5` |

## 3. Error codes
| Code | Status | Meaning | How to recover |
|---|---|---|---|
| `MALFORMED_REQUEST` | 400 | The body is not JSON at all | Fix the client's serialisation; do not retry unchanged ([example](../examples/registerProject/400-not-json.json)) |
| `UNAUTHENTICATED` | 401 | Not signed in, session ended, or bearer token missing, expired or of another client | Browser: sign in again. Script: get a new token and retry once ([example](../examples/getProject/401-not-signed-in.json)) |
| `FORBIDDEN` | 403 | Role missing, not the owner of the project, not the own verification, or CSRF token missing on POST/PATCH | Do not retry; request the role ([Authentication](../guides/authentication.md), section 5) ([example](../examples/createAccessKey/403-not-the-owner.json)) |
| `ACCOUNT_DEACTIVATED` | 403 | The account was deactivated | Stop; contact an administrator |
| `NOT_FOUND` | 404 | Unknown id, a project the caller may not open, or no such resource yet (no analysis run, no result) | Check the id; for "not yet", poll later ([example](../examples/getProject/404-unknown-project.json)) |
| `METHOD_NOT_ALLOWED` | 405 | The resource does not support the method (e.g. `DELETE /projects/1` by a signed-in user with a CSRF token; without one the CSRF check answers 403 first) | Use a documented method |
| `NOT_ACCEPTABLE` | 406 | `Accept` excludes `application/json` | Send `Accept: application/json` or none ([example](../examples/listRoles/406-not-acceptable.json)) |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | The body is not `application/json` | Send `Content-Type: application/json` ([example](../examples/registerProject/415-not-json-media-type.json)) |
| `VALIDATION_FAILED` | 422 | Field errors (section 2), or a decision that needs another verdict (ACCEPT without IMPROVES, no `fieldErrors`) | Correct the named fields; do not retry unchanged |
| `PROJECT_NAME_TAKEN` | 409 | The project name exists in any letter case; `projectName` echoes it | Choose another name ([example](../examples/registerProject/409-name-taken.json)) |
| `DECISION_CONFLICT` | 409 | The suggestion's status changed meanwhile, the decision would not change it, or the transition is not allowed; `currentStatus`, `decidedAt` and `decidedBy` tell the current state | Reload the suggestion, show the new state, decide again if still wanted ([example](../examples/decide/409-status-changed.json)) |
| `VERIFICATION_RUNNING` | 409 | A verification of the suggestion is queued or running; `runningVerificationId` names it | Poll that verification instead of starting another ([example](../examples/startVerification/409-already-running.json)) |
| `VERIFICATION_NOT_CANCELLABLE` | 409 | The verification is no longer queued | Nothing to do; wait for its result ([example](../examples/cancelVerification/409-not-queued.json)) |
| `SNAPSHOT_UPLOAD_OFFSET` | 409 | Not the next part of the upload, or bytes are missing; `offset` | Continue from `offset` ([example](../examples/uploadSnapshotPart/409-offset.json)) |
| `SNAPSHOT_IN_USE` | 409 | A queued or running verification uses the database copy | Wait for it, then delete ([example](../examples/deleteSnapshot/409-in-use.json)) |
| `SNAPSHOT_EXISTS` | 409 | A file with the same content is already registered in the project | Use the registered copy ([example](../examples/addSnapshot/409-same-content.json)) |
| `EMAIL_TAKEN` | 409 | The e-mail exists in the platform or in Keycloak, in any letter case | Use the existing account ([example](../examples/addUser/409-email-taken.json)) |
| `OWN_ACCOUNT` | 409 | An administrator tried to deactivate the own account or remove ADMINISTRATOR from it | Another administrator must do it ([deactivate](../examples/deactivateUser/409-own-account.json), [roles](../examples/setUserRoles/409-own-account.json)) |
| `NO_SNAPSHOT` | 422 | The project has no database copy | Register one first (`addSnapshot`) |
| `SUGGESTION_MERGED` | 409 | The suggestion is a duplicate index suggestion merged into another one (`mergedIntoId`, ADR 0034) | Do not retry; verify or decide the suggestion `mergedIntoId` instead |
| `STATEMENT_CHANGES_DATA` | 422 | The suggestion's statement is not a read query (`changesData` is true); the replay runs read queries only (I-06) | Do not retry; such a suggestion cannot be verified by replay |
| `INVALID_SCENARIO` | 422 | A scenario document fails the schema or the replay engine's rules, or its change is not the suggestion's (ADR 0042); `scenarioErrors` lists every message | Correct the document and store it again ([example](../examples/createScenario/422-other-index.json)) |
| `NO_WORKLOAD` | 422 | No recorded request in the chosen period | Choose a longer period or use the application first ([example](../examples/startVerification/422-no-workload.json)) |
| `SNAPSHOT_NOT_IN_FOLDER` | 422 | The file is not in the server folder, the name is invalid, or no folder is configured | Copy the dump into `QOPT_SNAPSHOT_DIR` and use its plain file name ([example](../examples/addSnapshot/422-not-in-folder.json)) |
| `SNAPSHOT_FORMAT` | 422 | Not a pg_dump custom-format archive | Create the dump with `pg_dump -Fc` |
| `SNAPSHOT_VERSION` | 422 | The dump comes from a PostgreSQL major version outside 9 to 18 | Dump from a supported server |
| `SNAPSHOT_TOO_LARGE` | 422 | The file is larger than an upload may be; `maxBytes` | Dump without the data of log tables, or use the server folder ([example](../examples/createSnapshotUpload/422-too-large.json)) |
| `SNAPSHOT_NO_SPACE` | 422 | Not enough free disk space on the server | Delete a copy, or ask the operator |
| `INTERNAL` | 500 | Unexpected error | Retry later for a read; for a write, read the state first (it may have succeeded). Report the `reference` ([example](../examples/hand-written/500-internal.json), hand-written) |

## 4. Retry rules
- Retry only `401` (after a new token), `500` and network errors, with a growing delay. Never retry a 4xx unchanged.
- Before retrying a POST after a 500 or a timeout, read the state: `registerProject` may have created the project
  (a retry then gives 409 `PROJECT_NAME_TAKEN`), `startVerification` may have queued a job (409
  `VERIFICATION_RUNNING` with its id). See [Idempotency and concurrency](idempotency-and-concurrency.md).
- The ingest endpoint of `qopt-ingest` answers with its own small body (`{"error": "..."}`), not Problem Details; see
  [Overview](../guides/overview.md), section 5.

## 5. Where errors are produced
One `@RestControllerAdvice` in `qopt-api` (`ApiExceptionHandler`) maps every exception to this format; Spring's own
errors (unreadable body, unsupported method or media type, missing parameter) and Spring Security's refusals
(`ProblemSecurityHandlers`) are mapped to the same codes. Each code knows its status (`ErrorCode` in
`qopt-service-commons`). The request lifecycle diagram in the [Overview](../guides/overview.md), section 4, shows
where in the chain each code arises.
