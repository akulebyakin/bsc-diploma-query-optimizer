# API used by the client

**Contract:** [`docs/api/openapi.yaml`](../api/openapi.yaml), OpenAPI 3.1, version `0.2.0`. It is still marked as a
**draft**: written from the screens of the UX specification and the data dictionary
([`docs/database/data-dictionary.md`](../database/data-dictionary.md)), updated for the back-end design (ADR 0019,
ADR 0021, step B1 of [`docs/backend/implementation-plan.md`](../backend/implementation-plan.md)); the services do not
implement it yet (ADR 0011). The client and its mock server follow it; a change goes to the contract first, then
`npm run api:types`, then the mock and the client.

The mock follows the contract by test: `qopt-web/src/mocks/contract.test.ts` (part of `npm test`) calls every
operation through the mock and validates status, content type and JSON body against the response schemas (Ajv,
JSON Schema 2020-12). It fails for an operation without a mock handler, a handler outside the contract, a status the
contract does not list, or a secured operation that answers a guest without 401. Answers the contract does not list
yet are named in the test with their reason (`notInContractYet`; empty since B1).

## How the client calls it
- One client, `qopt-web/src/shared/api/client.ts`, created once in `shared/api/instance.ts` with the base URL from
  `VITE_API_BASE_URL` (default `/api/v1`, same origin as the application).
- `api.get<T>(path, { query, signal })`, `api.post<T>(path, body)`, `api.patch<T>(path, body)`, `api.delete(path)`;
  empty and undefined query
  values are left out; `signal` comes from TanStack Query, so leaving a page cancels its requests.
- Authentication (ADR 0019): the API service is the OAuth 2.0 client of Keycloak; the browser holds only the HttpOnly
  `SESSION` cookie; requests use `credentials: same-origin`. State-changing requests carry `X-XSRF-TOKEN` read from
  the `XSRF-TOKEN` cookie. No token or password is stored by the client or written in the code.
  - Sign in: SCR-01 (`/sign-in`) keeps the page asked for (`next`, also in `sessionStorage` for the round trip) and
    "Sign in" loads `/oauth2/authorization/keycloak`. Back in the application, the guest guard opens the
    saved page. A refusal by the platform comes back as `/sign-in?error=ACCOUNT_DEACTIVATED` (ERR-02).
  - Sign out: the account menu submits a hidden form `POST /logout` with the CSRF token in `_csrf`; after the reload
    SCR-01 shows I-01.
  - 401 (`UNAUTHENTICATED`) on any call: SCR-01 with I-02 and the current page as `next`.
  - Both are behind `IdentityGateway` (`src/shared/api/identity.ts`). The demo build and the unit tests register
    `src/mocks/identity.ts`, which stands in for Keycloak with the page `/demo-sign-in` (e-mail and password of the
    demo accounts) and keeps the mock session in `sessionStorage`.
- Errors: non-2xx answers become `ApiError(status, problem)`; a failed connection is status 0, code `NETWORK`. Global
  handling: [architecture.md](architecture.md#api-layer-and-error-handling).
- Types: `src/shared/api/schema.gen.ts` is generated from the contract; short names in `src/shared/api/types.ts`.
- Hooks per resource (the only place that calls the client): `src/entities/*/api/*.ts`.

## Endpoints
| Method and path | Used by | Roles |
|---|---|---|
| `GET /session` | start-up: 200 user, 204 guest | any |
| `GET /projects`, `GET /projects/{id}` | SCR-02, project switcher | signed in |
| `POST /projects` | SCR-03 register project (key in the response only) | Administrator |
| `GET /projects/{id}/connection` | SCR-04 status, polled every 5 s | signed in |
| `POST /projects/{id}/access-key` | SCR-04 "Create new key" (C-02) | Administrator |
| `GET /projects/{id}/endpoints` | SCR-05 Endpoint filter | signed in |
| `GET /projects/{id}/problems?period=&size=200` | SCR-05 | signed in |
| `GET /problems/{id}` | SCR-06 pane or page | signed in |
| `GET /projects/{id}/suggestions?size=200` | SCR-10 | signed in |
| `GET /suggestions/{id}` | SCR-07 header | signed in |
| `POST /suggestions/{id}/decision` | SCR-09 accept, reject, reopen | Tech lead |
| `GET /suggestions/{id}/verification-options` | SCR-07 prefilled form | signed in |
| `POST /suggestions/{id}/verifications` | SCR-07 "Start verification" | Developer, Tech lead, DBA |
| `GET /projects/{id}/verifications?size=200` | SCR-11 | signed in |
| `GET /verifications/{id}` | SCR-08, polled every 5 s while active | signed in |
| `PATCH /verifications/{id}` `{"status":"CANCELLED"}` | SCR-08 (C-03), queued jobs only | own (Developer, DBA) or any (Tech lead) |
| `GET /verifications/{id}/result` | SCR-09 | signed in |
| `GET`/`POST /projects/{id}/snapshots`, `DELETE /projects/{id}/snapshots/{id}` | SCR-12 | signed in / DBA, Administrator |
| `POST /projects/{id}/snapshot-uploads`, `PUT .../{uploadId}?offset=` (8 MB parts, up to 3 retries), `POST .../complete`, `DELETE` | SCR-12 | DBA, Administrator |
| `GET /users?size=200`, `POST /users`, `PATCH /users/{id}` `{"active":false}`, `GET /roles` | SCR-13 | Administrator |

Not used by the client: `POST /projects/{id}/analyses` and `GET /projects/{id}/analyses/latest` (experiment scripts,
with a Keycloak bearer token). Lists answer an envelope `{ items, page }`; the client asks for the largest page
(`size=200`) because it filters, searches and sorts on the client; paging in the interface comes with B12.

## Examples
Current user after the Keycloak sign-in:
```http
GET /api/v1/session
Cookie: SESSION=...
```
```http
HTTP/1.1 200 OK
Content-Type: application/json

{ "id": 2, "displayName": "A. P.", "email": "tech.lead@example.org", "roles": ["TECH_LEAD", "DEVELOPER"], "lastProjectId": 1 }
```
A guest gets `204`; any other call without a session gets `401` with `{ "status": 401, "code": "UNAUTHENTICATED" }`.

Cancel a queued verification (C-03):
```http
PATCH /api/v1/verifications/1001
Content-Type: application/json
X-XSRF-TOKEN: ...

{ "status": "CANCELLED" }
```
`200` with the verification (status `CANCELLED`); `409` with `VERIFICATION_NOT_CANCELLABLE` when it has started.

Register a project (SCR-03):
```http
POST /api/v1/projects
X-XSRF-TOKEN: <from the XSRF-TOKEN cookie>
Content-Type: application/json

{ "name": "Spring PetClinic" }
```
```json
{
  "project": { "id": 3, "name": "Spring PetClinic", "queriesLast24h": 0, "openProblems": 0, "registeredAt": "2026-11-24T09:12:00Z" },
  "accessKey": "qopt_<shown once>",
  "settings": ["qopt.enabled=true", "qopt.token=<access key>", "qopt.collector-url=https://qopt.example.org", "qopt.app-packages=org.springframework.samples.petclinic"]
}
```
Name used in any letter case: `409 { "code": "PROJECT_NAME_TAKEN" }` -> ERR-03 under the field.

Problems of a project (SCR-05):
```http
GET /api/v1/projects/1/problems?period=24h
```
```json
{
  "hasQueries": true,
  "fullScanSkipped": false,
  "items": [
    { "id": 101, "type": "N_PLUS_ONE", "status": "OPEN", "title": "Visits loaded one pet at a time",
      "summary": "14 repeated queries per request", "endpoint": "GET /owners",
      "placeInCode": "OwnerController.processFindForm()", "calls": 1840, "shareOfTime": 0.62,
      "lastDetectedAt": "2026-11-24T08:48:00Z" }
  ]
}
```

Start a verification (SCR-07):
```http
POST /api/v1/suggestions/201/verifications
Content-Type: application/json

{ "snapshotId": 1, "workloadId": "GET /owners|24h", "repetitions": 10 }
```
`201` with the queued verification; already running: `409 { "code": "VERIFICATION_RUNNING", "runningVerificationId": 305 }`
-> ERR-06 with a link; no database copy: `422 NO_SNAPSHOT` -> ERR-05; no recorded executions: `422 NO_WORKLOAD` -> ERR-07.

Verification result (SCR-09), shortened:
```json
{
  "verdict": "IMPROVES", "ratio": 0.22, "ciLower": 0.21, "ciUpper": 0.23, "neutralLower": 0.95, "neutralUpper": 1.05,
  "baselineCv": 0.03, "cvLimit": 0.1,
  "before": { "medianMs": 14.2, "p95Ms": 14.5, "queriesPerRequest": 21 },
  "after": { "medianMs": 3.1, "p95Ms": 3.4, "queriesPerRequest": 8 },
  "measurements": [{ "sequenceNo": 1, "variant": "BEFORE", "durationMs": 14.31, "statementCount": 21 }],
  "conditions": { "warmupRuns": 3, "cpuLimit": 2, "memoryLimitMb": 2048, "latencyMs": 0.5, "orderSeed": 4501, "synthesisSeed": 9401 }
}
```

Decide (SCR-09):
```http
POST /api/v1/suggestions/201/decision
Content-Type: application/json

{ "decision": "REJECT", "reason": "Batch size 20 loads too many rows on the vets page.", "expectedStatus": "VERIFIED" }
```
If the stored status is no longer `expectedStatus`, nothing is written:
`409 { "code": "DECISION_CONFLICT", "decidedBy": "A. P.", "decidedAt": "...", "currentStatus": "ACCEPTED" }` -> ERR-09.

## Error codes and messages
| `code` | HTTP | Message (UX spec 5.11) |
|---|---|---|
| `UNAUTHENTICATED` | 401 | redirect to SCR-01 with I-02 |
| `INVALID_CREDENTIALS` | 401 | ERR-01 |
| `ACCOUNT_DEACTIVATED` | 403 | ERR-02 |
| `FORBIDDEN` | 403 | SCR-14 ERR-17 (page) or toast; ERR-08 on the Verify form |
| `NOT_FOUND` | 404 | SCR-14 ERR-18 |
| `VALIDATION_FAILED` | 422 | V-xx under the field (`fieldErrors[].field`, `code`) |
| `PROJECT_NAME_TAKEN` | 409 | ERR-03 |
| `VERIFICATION_RUNNING` | 409 | ERR-06 |
| `NO_SNAPSHOT`, `NO_WORKLOAD` | 422 | ERR-05, ERR-07 |
| `DECISION_CONFLICT` | 409 | ERR-09 |
| `SNAPSHOT_EXISTS`, `SNAPSHOT_FORMAT`, `SNAPSHOT_NOT_IN_FOLDER`, `SNAPSHOT_VERSION` | 409/422 | ERR-14, V-12, V-16, ERR-15 |
| `EMAIL_TAKEN`, `OWN_ACCOUNT` | 409 | ERR-16, I-09 |
| `INTERNAL` (+ `reference`) | 5xx | ERR-11 in lists, ERR-19 for actions |
| `NETWORK` (client only) | - | ERR-13 banner |

The server sends codes, never interface text; the texts live in `qopt-web/src/shared/config/messages.ts`.
