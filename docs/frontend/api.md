# API used by the client

**Contract:** [`docs/api/openapi.yaml`](../api/openapi.yaml), OpenAPI 3.1, version `0.1.0-draft`. It is a **draft**:
written from the screens of the UX specification and the data dictionary
([`docs/database/data-dictionary.md`](../database/data-dictionary.md)); the platform does not implement it yet
(ADR 0011). The client and its mock server follow it; a change goes to the contract first, then
`npm run api:types`, then the mock and the client.

The mock follows the contract by test: `qopt-web/src/mocks/contract.test.ts` (part of `npm test`) calls every
operation through the mock and validates status, content type and JSON body against the response schemas (Ajv,
JSON Schema 2020-12). It fails for an operation without a mock handler, a handler outside the contract, a status the
contract does not list, or a secured operation that answers a guest without 401. Answers the contract does not list
yet are named in the test with their reason (`notInContractYet`).

## How the client calls it
- One client, `qopt-web/src/shared/api/client.ts`, created once in `shared/api/instance.ts` with the base URL from
  `VITE_API_BASE_URL` (default `/api/v1`, same origin as the application).
- `api.get<T>(path, { query, signal })`, `api.post<T>(path, body)`, `api.delete(path)`; empty and undefined query
  values are left out; `signal` comes from TanStack Query, so leaving a page cancels its requests.
- Authentication: the session cookie set by `POST /session` (HttpOnly, the client cannot read it); requests use
  `credentials: same-origin`. State-changing requests carry `X-XSRF-TOKEN` read from the `XSRF-TOKEN` cookie. No token
  or password is stored by the client or written in the code.
- Errors: non-2xx answers become `ApiError(status, problem)`; a failed connection is status 0, code `NETWORK`. Global
  handling: [architecture.md](architecture.md#api-layer-and-error-handling).
- Types: `src/shared/api/schema.gen.ts` is generated from the contract; short names in `src/shared/api/types.ts`.
- Hooks per resource (the only place that calls the client): `src/entities/*/api/*.ts`.

## Endpoints
| Method and path | Used by | Roles |
|---|---|---|
| `GET /session` | start-up: 200 user, 204 guest | any |
| `POST /session` | SCR-01 sign in | guest |
| `DELETE /session` | account menu "Sign out" | signed in |
| `GET /projects`, `GET /projects/{id}` | SCR-02, project switcher | signed in |
| `POST /projects` | SCR-03 register project (key in the response only) | Administrator |
| `GET /projects/{id}/connection` | SCR-04 status, polled every 5 s | signed in |
| `POST /projects/{id}/access-key` | SCR-04 "Create new key" (C-02) | Administrator |
| `GET /projects/{id}/endpoints` | SCR-05 Endpoint filter | signed in |
| `GET /projects/{id}/problems?period=` | SCR-05 | signed in |
| `GET /problems/{id}` | SCR-06 pane or page | signed in |
| `GET /projects/{id}/suggestions` | SCR-10 | signed in |
| `GET /suggestions/{id}` | SCR-07 header | signed in |
| `POST /suggestions/{id}/decision` | SCR-09 accept, reject, reopen | Tech lead |
| `GET /suggestions/{id}/verification-options` | SCR-07 prefilled form | signed in |
| `POST /suggestions/{id}/verifications` | SCR-07 "Start verification" | Developer, Tech lead, DBA |
| `GET /projects/{id}/verifications` | SCR-11 | signed in |
| `GET /verifications/{id}` | SCR-08, polled every 5 s while active | signed in |
| `POST /verifications/{id}/cancel` | SCR-08 (C-03) | own (Developer, DBA) or any (Tech lead) |
| `GET /verifications/{id}/result` | SCR-09 | signed in |
| `GET`/`POST /projects/{id}/snapshots` | SCR-12 | signed in / DBA |
| `GET`/`POST /users`, `POST /users/{id}/deactivate`, `GET /roles` | SCR-13 | Administrator |

## Examples
Sign in (SCR-01):
```http
POST /api/v1/session
Content-Type: application/json

{ "email": "tech.lead@example.org", "password": "********" }
```
```http
HTTP/1.1 200 OK
Set-Cookie: SESSION=...; HttpOnly; Secure; SameSite=Lax
Content-Type: application/json

{ "id": 2, "displayName": "A. P.", "email": "tech.lead@example.org", "roles": ["TECH_LEAD", "DEVELOPER"], "lastProjectId": 1 }
```
Wrong password: `401` with `{ "status": 401, "code": "INVALID_CREDENTIALS" }` -> ERR-01. Deactivated account after a
correct password: `403` with `ACCOUNT_DEACTIVATED` -> ERR-02.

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
-> ERR-06 with a link; no database copy: `422 NO_SNAPSHOT` -> ERR-05; no recorded requests: `422 NO_WORKLOAD` -> ERR-07.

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
