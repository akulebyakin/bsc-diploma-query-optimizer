# Tutorial: from a connected application to a verified decision

This tutorial walks through the main workflow of the platform with the API only: connect an application, find its
problems, verify a suggested fix by replaying the recorded load on a database copy, and record a decision. Each step
names the operation, shows the request and shows a real response of the service (captured on the demo data by
`ApiExamplesIT`, linked as "example").

Read [Getting started](getting-started.md) first: it sets `QOPT`, `KEYCLOAK` and `TOKEN` and explains errors.

```mermaid
flowchart LR
  A[1 Register project] --> B[2 Connect collector]
  B --> C[3 Register database copy]
  C --> D[4 Run analysis]
  D --> E[5 List problems]
  E --> F[6 Start verification]
  F --> G[7 Poll and read result]
  G --> H[8 Record decision]
```

## Before you start
- **Roles.** Each step needs a role ([Authentication](authentication.md), section 5): registering a project needs
  ADMINISTRATOR, a database copy DBA or ADMINISTRATOR, starting a verification DEVELOPER, TECH_LEAD or DBA, a
  decision TECH_LEAD. For the tutorial, give the scripts account the roles ADMINISTRATOR, TECH_LEAD and DBA on the Administration page; in
  real use these are different people.
- **A token that is fresh.** Tokens live 5 minutes. A helper that fetches a new one for each call:

```bash
token() {
  curl -s -X POST "$KEYCLOAK/protocol/openid-connect/token" -d grant_type=client_credentials \
    -d client_id=qopt-scripts --data-urlencode "client_secret=$QOPT_SCRIPTS_CLIENT_SECRET" | jq -r .access_token
}
api() {  # api METHOD PATH [JSON-BODY]
  curl -s -X "$1" "$QOPT$2" -H "Authorization: Bearer $(token)" -H 'Content-Type: application/json' \
    ${3:+-d "$3"}
}
```

Bearer requests need no CSRF token (a script sends the token explicitly; a browser never does on its own).

- **Shortcut.** The demo data ([`docs/database/test-data.md`](../../database/test-data.md)) already contains a
  connected PetClinic project with problems, suggestions and a finished verification. To try steps 5 to 8 without an
  application, load it (`docs/run-locally.md`, section 1.4) and use the project `petclinic-demo`.

## Step 1: register the application
`POST /projects` ([`registerProject`](../openapi.yaml)) creates the project and returns its access key once.

```bash
api POST /projects '{"name":"Spring PetClinic"}' | tee project.json | jq
```

Response `201` ([example](../examples/registerProject/201-registered.json)):

```json
{
  "project": { "id": 4, "name": "Spring PetClinic", "queriesLast24h": 0, "openProblems": 0,
               "registeredAt": "2026-11-27T09:13:22.490499Z", "hasSnapshot": false },
  "accessKey": "EXAMPLE-not-a-real-access-key-0000000000000",
  "settings": [
    "qopt.enabled=true",
    "qopt.token=EXAMPLE-not-a-real-access-key-0000000000000",
    "qopt.collector-url=<platform address>",
    "qopt.app-packages=<base package of your application>"
  ]
}
```

The key is not stored in plain text and cannot be shown again: keep it in the application's secret store. If it is
lost or leaked, `POST /projects/{projectId}/access-key` replaces it and the old key stops working. A name that is
already used in any letter case gives `409 PROJECT_NAME_TAKEN`
([example](../examples/registerProject/409-name-taken.json)).

```bash
PROJECT=$(jq .project.id project.json)
```

## Step 2: connect the collector
Add the starter to the Spring Boot application (`qopt-spring-boot4-starter`, or `qopt-spring-boot3-starter` for Boot 3;
see their READMEs) and the four settings from step 1, with the public address of the platform and the application's
base package, e.g. for PetClinic:

```properties
qopt.enabled=true
qopt.token=${QOPT_TOKEN}
qopt.collector-url=http://localhost:8088
qopt.app-packages=org.springframework.samples.petclinic
```

The collector sends batches of statements to `POST /api/v1/ingest/batches` of the service `qopt-ingest` with
`Authorization: Bearer <access key>` ([Overview](overview.md), cross-service contracts). Start the application and use
it, then watch the connection (the web interface polls every 5 seconds):

```bash
api GET "/projects/$PROJECT/connection" | jq '{state, queries, endpoints}'
```

`state` is `WAITING` until the first statement arrives ([example](../examples/getConnection/200-waiting.json)) and
`LIVE` while statements arrive; later `IDLE`, `SILENT` or `REJECTED` (ADR 0060,
[example](../examples/getConnection/200-receiving.json)).

## Step 3: register a database copy
A verification replays the load on a copy of the application's database. It is a custom-format dump
(`pg_dump -Fc`). Upload it in parts of `partBytes`; the answer to each part names the next `offset`:

```bash
FILE=petclinic-2026-11-26.dump; SIZE=$(stat -c %s "$FILE")
UPLOAD=$(api POST "/projects/$PROJECT/snapshot-uploads" \
  "{\"fileName\":\"$FILE\",\"sizeBytes\":$SIZE,\"lastModified\":0}")
ID=$(jq -r .id <<<"$UPLOAD"); PART=$(jq .partBytes <<<"$UPLOAD"); OFFSET=$(jq .offset <<<"$UPLOAD")
while [ "$OFFSET" -lt "$SIZE" ]; do
  OFFSET=$(tail -c +$((OFFSET + 1)) "$FILE" | head -c "$PART" | curl -sf -X PUT --data-binary @- \
    -H "Authorization: Bearer $(token)" -H 'Content-Type: application/octet-stream' \
    "$QOPT/projects/$PROJECT/snapshot-uploads/$ID?offset=$OFFSET" | jq .offset)
done
api POST "/projects/$PROJECT/snapshot-uploads/$ID/complete" | jq
```

After a broken connection repeat the first call: it finds the unfinished upload and its `offset`. A file over
`upload.maxBytes` (2 GB) gives `422 SNAPSHOT_TOO_LARGE`; an operator puts it into the server folder instead
(`folder.path` of `listSnapshots`), and then:

```bash
api POST "/projects/$PROJECT/snapshots" '{"fileName":"petclinic-2026-11-26.dump"}' | jq
```

Response `201` ([example](../examples/addSnapshot/201-registered.json)). A file that is not in the folder gives
`422 SNAPSHOT_NOT_IN_FOLDER` ([example](../examples/addSnapshot/422-not-in-folder.json)); the same content under
another name gives `409 SNAPSHOT_EXISTS`. (The full-scan check of the analysis uses a separate analysis database that
the operator configures on the worker, `qopt.analysis.jdbc-url`; without it full scans are not checked.)

## Step 4: run an analysis
The worker analyses new data automatically, at most once per minimum interval per project; a script can also ask for
a run now, for example at the end of a load test. The request is asynchronous
([Long-running operations](../reference/long-running-operations.md)):

```bash
REQUESTED=$(api POST "/projects/$PROJECT/analyses" | jq -r .requestedAt)    # 202 Accepted
until [[ "$(api GET "/projects/$PROJECT/analyses/latest" | jq -r '.startedAt // empty')" > "$REQUESTED" ]]; do
  sleep 5
done
api GET "/projects/$PROJECT/analyses/latest" | jq
```

The comparison works because both values are ISO 8601 instants in UTC. A run looks like this
([example](../examples/getLatestAnalysis/200-partial.json)):

```json
{ "id": 1, "projectId": 1, "snapshotId": 1, "startedAt": "2026-11-21T19:32:42.833252Z",
  "finishedAt": "2026-11-21T19:33:42.833252Z", "statements": 1026, "requests": 74,
  "fullScanStatus": "PARTIAL", "problemsDetected": 2 }
```

`PARTIAL` means planning stopped at its time or fingerprint limit; `SKIPPED` means no analysis database was available,
so full scans were not checked.

## Step 5: find the problems and their suggestions
```bash
api GET "/projects/$PROJECT/problems?period=7d" | jq '.items[] | {id, type, title, endpoint, shareOfTime}'
```

On the demo data ([example](../examples/listProblems/200-last-7-days.json)), the first item is an N+1 problem that
takes 89 % of the database time of its endpoint:

```json
{ "id": 3, "type": "N_PLUS_ONE", "title": "Same query repeated: visits",
  "endpoint": "GET /owners/{ownerId}", "shareOfTime": 0.8913 }
```

The default period is the last 24 hours; an empty `items` with `"hasQueries": true` means data exists but nothing was
detected in that period ([example](../examples/listProblems/200-nothing-in-24h.json)). Open one problem to see its
evidence and suggestions:

```bash
api GET /problems/1 | jq '{title, query, fullScan, suggestions: [.suggestions[] | {id, kind, title, status}]}'
```

The full-scan problem of the demo data has the suggestion "Index on owners(last_name) for prefix search"
([example](../examples/getProblem/200-full-scan.json)). Note its `id` (2 on the demo data):

```bash
SUGGESTION=2
```

## Step 6: start a verification
Ask for the form values first; they list the recorded workloads and the database copies:

```bash
api GET "/suggestions/$SUGGESTION/verification-options" | jq
```

```json
{
  "workloads": [
    { "id": "GET /owners|24h", "label": "Recorded executions of the query, last 24 hours", "requests": 0 },
    { "id": "GET /owners|7d",  "label": "Recorded executions of the query, last 7 days",  "requests": 40 },
    { "id": "GET /owners|30d", "label": "Recorded executions of the query, last 30 days", "requests": 40 }
  ],
  "snapshots": [ { "id": 1, "fileName": "petclinic-2026-11-01.dump", "serverVersion": "18.0", "...": "..." } ],
  "defaultRepetitions": 10, "minRepetitions": 10, "maxRepetitions": 50
}
```

([example](../examples/getVerificationOptions/200-options.json)). Pick a workload with requests and start:

```bash
api POST "/suggestions/$SUGGESTION/verifications" \
  '{"snapshotId":1,"workloadId":"GET /owners|7d","repetitions":10}' | tee verification.json | jq
VERIFICATION=$(jq .id verification.json)
```

Response `201` with status `QUEUED` and its place in the worker queue
([example](../examples/startVerification/201-queued.json)). What can go wrong:

| Response | Meaning | What to do |
|---|---|---|
| `409 VERIFICATION_RUNNING` | A verification of this suggestion is queued or running; `runningVerificationId` names it ([example](../examples/startVerification/409-already-running.json)) | Poll that one instead |
| `422 NO_WORKLOAD` | No recorded request in the chosen period ([example](../examples/startVerification/422-no-workload.json)) | Choose a longer period, or use the application first |
| `422 NO_SNAPSHOT` | The project has no database copy | Step 3 |
| `422 STATEMENT_CHANGES_DATA` | The suggestion's statement changes data (`changesData` is true); only read queries are replayed | Choose another suggestion |
| `403 FORBIDDEN` | The account lacks DEVELOPER, TECH_LEAD or DBA ([example](../examples/startVerification/403-administrator-only.json)) | Ask an administrator for the role |

A queued verification can be cancelled with `PATCH /verifications/{verificationId}` and `{"status":"CANCELLED"}`.

## Step 7: poll for the result
The worker restores the database copy in a container, replays the workload before and after the change and computes
a verdict. Poll every 5 seconds, as the web interface does, until a final status:

```bash
while :; do
  STATUS=$(api GET "/verifications/$VERIFICATION" | jq -r .status)
  case "$STATUS" in QUEUED|RUNNING) sleep 5 ;; *) break ;; esac
done
echo "$STATUS"
```

`DONE` has a verdict ([example](../examples/getVerification/200-done.json)); `FAILED` and `REFUSED` carry
`failureReason`; `CANCELLED` was cancelled. For `DONE`, read the result:

```bash
api GET "/verifications/$VERIFICATION/result" | jq '{verdict, ratio, ciLower, ciUpper, baselineCv, before, after}'
```

```json
{
  "verdict": "IMPROVES", "ratio": 0.1231, "ciLower": 0.1184, "ciUpper": 0.128, "baselineCv": 0.0402,
  "before": { "medianMs": 97.4, "p95Ms": 102.395, "queriesPerRequest": 2.0 },
  "after":  { "medianMs": 11.75, "p95Ms": 12.4325, "queriesPerRequest": 2.0 }
}
```

([example](../examples/getVerificationResult/200-improves.json); synthetic demo numbers, not a measurement.) The
after/before time ratio is about 0.12 and its 95 % confidence interval lies below the neutral zone 0.95-1.05, so the
verdict is IMPROVES. A result also lists every measured run and the replay conditions (seeds, limits, image digest),
so the run can be repeated.

## Step 8: record the decision
A tech lead accepts or rejects. `expectedStatus` is the status you showed; it protects against two people deciding at
the same time ([Idempotency and concurrency](../reference/idempotency-and-concurrency.md)). After a finished
verification the suggestion is `VERIFIED`:

```bash
api POST "/suggestions/$SUGGESTION/decision" '{"decision":"ACCEPT","expectedStatus":"VERIFIED"}' \
  | jq '{status, history: .history[-1]}'
```

ACCEPT is allowed only when the latest verdict is IMPROVES (otherwise `422 VALIDATION_FAILED`). A rejection needs a
reason of at least 10 characters:

```json
{ "decision": "REJECT", "reason": "Batch size 20 loads too many rows on the vets page.", "expectedStatus": "VERIFIED" }
```

([request example](../examples/decide/request-reject.json), [response](../examples/decide/200-rejected.json)). If
someone else decided meanwhile, nothing is written and the answer is `409 DECISION_CONFLICT` with the current status
and who changed it ([example](../examples/decide/409-status-changed.json)): reload the suggestion, then decide again.

## What you have now
The suggestion carries a decision with its evidence: the verification result and the status history. Apply the
change in the application yourself; the platform suggests and verifies, it does not change your code or database.
