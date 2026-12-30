# Changelog of the platform API

Versions of `docs/api/openapi.yaml` (`info.version`); the API path stays `/api/v1`. Dates are those of the merge to
`main`. Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); rules: [Versioning](reference/versioning.md).

## 0.27.0 - 2026-12-30
### Added
- `PlannedFix.lostAt` and `now`: a fix that worked, but has no effect since the application started again (ADR 0114).
  Additive.
### Changed
- `PlannedFix.live` counts only requests after the latest start of the application, not after the first one, and
  `restartedAt` is that latest start.

## 0.26.0 - 2026-12-30
### Added
- `QueryStatistics.runs` and `queues` with the schemas `RunOutcomes` and `TopicLag`; `EndpointTimes.failedRequests`
  (ADR 0113). Additive; empty or null for what the application does not report.

## 0.25.0 - 2026-12-29
### Added
- `getQueryStatistics` (`GET /projects/{projectId}/live/query-statistics`); schemas `QueryStatistics`, `QueryFigures`,
  `QueryStatisticsPoint`, `OriginStatistics`, `EndpointQueryFigures`, `QueryEntry`, `QueryProblem`, `LatestQueries`, `LatestQuery`,
  `QueryExecution` (ADR 0112). Additive.

## 0.24.0 - 2026-12-29
### Added
- `ProblemDetail.fixTitle`; `PlannedFix.liveMeasure` with the schema `LiveMeasure`; `EndpointTimes.lastRequestAt`; `RunQueries.latest` with the
  schema `LatestRun` (ADR 0111). Additive.
### Changed
- `PlannedFix.title` of a problem without a suggestion says what to do, not what is wrong.
- `PlannedFix.live`: a fix without an index for a problem of one slow query (full scan, count of a page, unlimited
  result, foreign key without an index) also works when the query itself becomes 20 % faster.

## 0.23.0 - 2026-12-28
### Added
- `undoCodeChanged` (`DELETE /projects/{projectId}/fix-plan/fixes/{fixId}/code-changed`) and `setApplicationUrl`
  (`PUT /projects/{projectId}/fix-plan/application-url`); schemas `ApplicationUrlRequest`, `MergedPullRequest`;
  `FixPlan.applicationUrl`, `PullRequest.startedBy`, `PlannedFix.codeChangedBy`, `restartedAt`, `mergedPullRequest`,
  `fixedAt`, `liveSeen`, `liveNeeded`; `ProblemSummary.wontFix` (before only in `ProblemDetail`) (ADR 0107). Additive.
### Changed
- A fix whose test showed an improvement goes into the code without a decision, so `FixStep` has no `ACCEPT` any more;
  a fix that works live keeps its result; `markWontFix` takes the problem's fixes out of the plan, and `addPlannedFix`
  answers 422 for a problem with that mark (ADR 0107).
- `listProblems`: `period` applies to open problems only.

## 0.22.0 - 2026-12-28
### Added
- `VerificationResult.queries`: every query of one replayed request before and after the change, with its executions and
  time (ADR 0108); schemas `QueryChange` and `QueryLoad`. Additive; empty for older results.
### Fixed
- `queriesPerRequest` of a batch write counted the statements of a whole measured run.

## 0.20.0 - 2026-12-28
### Added
- `getCodePlace` (`GET /problems/{problemId}/code-place`), schema `CodePlace`: the recorded line and a link to it in the
  connected repository (ADR 0106). Additive.

## 0.19.0 - 2026-12-28
### Changed
- `placeInCode` is null and `callPath` empty for `DUPLICATE_INDEX` and `OPEN_SESSION_IN_VIEW` (ADR 0105). No schema
  change.

## 0.18.0 - 2026-12-28
### Added
- Templates `PROBLEM_WHY_SLOW`, `PROBLEM_FIX` and `PROBLEM_PLACE` of `sendMessage`: the ready questions about a problem
  (ADR 0104). Additive.

## 0.17.0 - 2026-12-28
### Changed
- `Verification.step` is set while a verification runs and `Verification.run` counts the measured runs of step 3; both
  were null until the end (ADR 0103). No schema change.

## 0.16.0 - 2026-12-28
### Added
- Connecting a repository through a GitHub App (ADR 0102): `registerGitHubApp`, `signInToGitHub`,
  `listRepositoryChoices`, `returnFromGitHub`; `addWorkflow` opens a pull request with the workflow; schemas
  `GitHubAppManifest`, `GitHubSignIn`, `RepositoryChoices`, `RepositoryChoice`, `AddWorkflowRequest`;
  `ProjectRepository.appRegistered`, `ProjectRepository.workflowPullRequestUrl`. Additive.
### Changed
- `ConnectRepositoryRequest.token` is optional: without it the GitHub App is used.

## 0.15.0 - 2026-12-28
### Added
- `getRunQueries` (`GET /projects/{projectId}/live/queries`); schemas `RunQueries`, `AverageQuery`, `RecordedRun`,
  `RunQuery`, `RunQueryBar`: the queries inside a request or a run of background work (ADR 0101). Additive.

## 0.14.0 - 2026-12-28
### Added
- `markWontFix` (`PUT /problems/{problemId}/wont-fix`) and `clearWontFix` (`DELETE`, same path); schemas `WontFix`,
  `WontFixRequest`; `ProblemDetail.wontFix` (ADR 0099). Additive.
- `ProblemStatus` value `WONT_FIX`, also in the `status` filter of `listProblems` (ADR 0099). Additive.

## 0.13.0 - 2026-12-28
### Added
- `heldMedianMs` and `heldMaxMs` in `WorkFigures` and `EndpointLoad`: how long a run kept a connection (ADR 0098).
  Additive.
- `ProblemType` value `FK_WITHOUT_INDEX` (ADR 0098). Additive.

## 0.12.0 - 2026-12-27
### Added
- `EndpointAnalyticsPoint.p95ResponseMs`: the 95th percentile of the response time for every step of the series
  (ADR 0076). Additive.

## 0.11.0 - 2026-12-26
### Added
- The fix plan of a project (ADR 0091): `getFixPlan`, `addPlannedFix` (`/projects/{projectId}/fix-plan/fixes`),
  `removePlannedFix` (`.../{fixId}`) and `markCodeChanged` (`/projects/{projectId}/fix-plan/code-changed`); schemas
  `FixPlan`, `PlannedFix`, `FixStep`, `LiveResult`, `EndpointLoad`, `AddPlannedFixRequest`, `CodeChangedRequest`. Additive.
- Pull requests from the fix plan (ADR 0092): `createPullRequest` (`/projects/{projectId}/fix-plan/pull-request`),
  `getRepository`, `connectRepository` and `disconnectRepository` (`/projects/{projectId}/repository`);
  `FixPlan.repository`, `FixPlan.pullRequest`; code `GITHUB_UNAVAILABLE`. Additive.
- `listVersionTests` (`GET /projects/{projectId}/version-tests`) and `getVersionTests`
  (`GET /projects/{projectId}/version-tests/result`); schemas `VersionTestList`, `TestedVersions`, `VersionTests`,
  `VersionTest`, `VersionTestFigures`, `VersionTestRange`, `ChangedStatement`: versions tested under equal conditions
  and the work that was not tested (ADR 0093). Additive.
- `listVersions` (`GET /projects/{projectId}/versions`) and `compareVersions`
  (`GET /projects/{projectId}/version-comparison`); schemas `VersionList`, `ApplicationVersion`, `VersionComparison`,
  `ComparedVersion`, `ComparedWork`, `WorkFigures`, `TimeRatio`: the recorded runs of two versions of the application,
  per kind of work (ADR 0090). Additive.
- `ProblemType` values `HELD_CONNECTION` and `ROWS_READ_AGAIN`, `ProblemMeasure.unit` value `MILLISECONDS` (ADR 0087).
  Additive.

## 0.10.0 - 2026-12-26
### Changed
- SQL of background work (ADR 0086, #393):
  - `Workload.requests` counts recorded executions of the statement in every request and background run. Before, it
    counted requests of the main finding's endpoint, so SQL of a job could not be verified.
  - The replay uses the chosen period; `VerificationResult.workload` names it. Before, it was always null.
- Findings of the system test of 2026-12-25 (ADR 0074, #367-#387):
  - `ProblemSummary.shareOfTime` may be null: the share was not measured. Before, it was 0.
  - The verdict is `IMPROVES` or `DEGRADES` only when the whole interval lies outside the neutral zone.
    `VerificationResult.cvLimit` no longer changes it.
  - Every time of a verification (`medianMs`, `p95Ms`, `durationMs`, `beforeMedianMs`, `afterMedianMs`) is the time of
    one request. Before, it was the time of a whole measured run.
- `ProblemSummary.leadProblemId` and `ProblemDetail.sameQuery` also join findings that the same missing index explains
  (ADR 0085).
- `AddUserRequest.temporaryPassword`: `minLength` 7 instead of 12; it needs a Latin letter and a symbol, otherwise 422
  `FORMAT` (ADR 0072).
- Projects are open to their owner, members and administrators only (ADR 0073): `listProjects` returns those, and every
  operation on another project or its problems, suggestions and verifications answers 404. `listSuggestions` and
  `listVerifications` answer 404 for an unknown project instead of an empty page.
- `addSnapshot` is open to ADMINISTRATOR too (ADR 0078).
- `registerProject` is open to every role; `createAccessKey` to the owner of the project and administrators.

### Added
- `VerificationResult.saving` (schema `RunSaving`): estimated time saved per request or background run (ADR 0086).
  Additive.
- Database copies uploaded in parts and deleted (ADR 0078), DBA or ADMINISTRATOR: `createSnapshotUpload`,
  `uploadSnapshotPart`, `completeSnapshotUpload`, `cancelSnapshotUpload` (`/projects/{projectId}/snapshot-uploads`) and
  `deleteSnapshot`; `SnapshotList.folder` and `SnapshotList.upload`; `Snapshot.uploaded`; codes `SNAPSHOT_TOO_LARGE`,
  `SNAPSHOT_NO_SPACE`, `SNAPSHOT_UPLOAD_OFFSET`, `SNAPSHOT_IN_USE`. Additive. `SnapshotList.files` is deprecated: use
  `folder.files`.
- `getEndpointAnalytics` (`GET /projects/{projectId}/live/analytics`; schemas `EndpointAnalytics`,
  `EndpointAnalyticsPoint`, `EndpointTimes`, `EndpointProblem`, `EndpointSuggestion`): request times per endpoint for a
  period from 5 minutes to all time, with the endpoint's problems and suggestions; `LiveIngest.requestsPerSecond`
  (ADR 0076). Additive.
- `getEndpointAnalytics`: parameter `kind`, and `kind`, `totalDatabaseMs`, `isNew` and `databaseGrowth` per endpoint
  (ADR 0086). Additive.
- `listProblemTypes` (`GET /problem-types`, open to guests; schemas `ProblemTypeInfo`, `ProblemTypeExample`): the
  catalogue of everything the platform can find (ADR 0084). `CreateConversationRequest.problemType`,
  `AssistantConversation.problemType` and the templates `EXPLAIN_PROBLEM_TYPE`, `PROBLEM_TYPE_EXAMPLE` and
  `PROBLEM_TYPE_FIX` let the assistant explain a kind of problem. Additive.
- Members of a project (ADR 0073): `listMembers`, `addMember` (`GET`, `POST /projects/{projectId}/members`) and
  `removeMember` (`DELETE /projects/{projectId}/members/{userId}`); schemas `ProjectMember`, `AddMemberRequest`;
  `ProjectSummary.canManage`.
- System test of 2026-12-25 (ADR 0074): `ProblemSummary.leadProblemId`, `ProblemDetail.sameQuery` (schema
  `RelatedProblem`), `SnapshotList.files`, and in the conditions of a result `requestsPerRun`, `copyVersion`,
  `serverVersion`, `emptyQueryMs` and `notes`. Additive.
- Repeated queries of a chatty request (ADR 0081): `ProblemDetail.topQueries` (schema `TopQuery`) links each of them
  to its own finding and best suggestion, and `ProblemSummary.measure` (schema `ProblemMeasure`) holds the one number
  that says how large a problem is. Additive. The titles of three types are plainer: "Same query repeated: visits",
  "Search without an index: owners by city", "Too many queries per request" ("per run" for background work, ADR 0086).
- `getLiveIngest` (`GET /projects/{projectId}/live`, schemas `LiveIngest`, `LiveIngestWindow`) and
  `streamLiveIngest` (`GET /projects/{projectId}/live/stream`, `text/event-stream`): live ingest telemetry of a
  project (cumulative counts, newest batch time, one- and five-minute windows) as a snapshot and as Server-Sent
  Events (ADR 0047, `docs/realtime/README.md`). Additive; existing clients need no change.
- `LiveIngest.slowestEndpoints` (schema `LiveIngestEndpoint`): statements, requests, mean and 95th percentile of the
  statement execution time per endpoint over the last five minutes, at most five endpoints, highest percentile
  first. Added before 0.10.0 was released.
- Checks of the catalog (ADR 0050, `docs/checks/README.md`): `ProblemType` gains `REPEATED_QUERY`,
  `CHATTY_REQUEST`, `WRITE_ONE_BY_ONE`, `SEQUENCE_PER_ROW`, `PAGE_COUNT_SCAN`, `UNBOUNDED_RESULT` and
  `DUPLICATE_INDEX`; `ProblemDetail.facts` (schema `ProblemFact`, always present, empty for N_PLUS_ONE and
  FULL_SCAN) carries their evidence; `noSuggestionReason` is also set for them. A client with an exhaustive switch
  over `ProblemType` must handle the new values. Added before 0.10.0 was released.
- Models of the assistant chosen in the web interface (ADR 0054), ADMINISTRATOR only: `getAssistantSettings`
  (`GET /assistant/settings`), `saveAssistantModel` (`PUT /assistant/settings/{slotId}`), `removeAssistantModel`
  (`DELETE /assistant/settings/{slotId}`) and `testAssistantModel` (`POST /assistant/settings/{slotId}/test`); schemas
  `AssistantSettings`, `AssistantProvider`, `AssistantModelSetting`, `AssistantModelRequest`,
  `AssistantModelTestResult`. The key is write-only. A saved primary switches the assistant on, so `getAssistant` and
  the other assistant operations may answer although `QOPT_ASSISTANT_CHAT_ENABLED` is false. Added before 0.10.0
  was released.
- Mapping checks (ADR 0064): `ProblemType` gains `EAGER_FETCH`, `IN_MEMORY_PAGINATION` and
  `OPEN_SESSION_IN_VIEW`, found from the JPA mapping the collector reports; their evidence is in `facts`. A client
  with an exhaustive switch over `ProblemType` must handle them. Added before 0.10.0 was released.
- Trace before and after a fix (ADR 0065): optional `ProblemDetail.trace` (schemas `TraceComparison`,
  `TraceMeasure`): requests, executions of the statement per request, statements per request and largest JDBC batch
  in the first analysis that found the problem and in the newest later one, with `change` FEWER, SAME or MORE.
  Additive. Added before 0.10.0 was released.
- Batch write suggestions (ADR 0066): `SuggestionKind` gains `BATCH_WRITE` for `WRITE_ONE_BY_ONE` problems with
  single-row INSERTs. `changesData` is false for it and `startVerification` accepts it: the INSERTs are replayed one
  by one and as one batch in rolled-back transactions. A client with an exhaustive switch over `SuggestionKind` must
  handle it. Added before 0.10.0 was released.
- Profile page (ADR 0056), every role: `getProfile` (`GET /profile`) returns the own account with name and e-mail
  in clear; `updateProfile` (`PATCH /profile`, schema `ProfileUpdate`) changes the own full name. Schema `Profile`.
  Additive. Added before 0.10.0 was released.
- Connection status (ADR 0060): `ConnectionStatus` gains `lastSeenAt`, `lastDataAt`, `rejectedRequests` and
  `replacedKeyHint`; `ProjectSummary` gains `connection` and `lastDataAt`. Shared schema `ConnectionState`.
- Explanation of a suggestion by the assistant (ADR 0068): `SendMessageRequest.template` gains `EXPLAIN_SUGGESTION`
  with the new member `suggestionId`; `AssistantMessage.template` may return it. Additive. Added before 0.10.0 was
  released.
### Changed
- `ConnectionStatus.state` is now `ConnectionState`: `WAITING`, `LIVE`, `IDLE`, `SILENT`, `REJECTED` (ADR 0060).
  `RECEIVING` is gone; a client that tested for it should test for "not `WAITING`". Changed before 0.10.0 was
  released.
- Keys of AI agents (ADR 0063), every role: `listAgentKeys` (`GET /profile/agent-keys`), `createAgentKey`
  (`POST /profile/agent-keys`, key shown once) and `revokeAgentKey` (`DELETE /profile/agent-keys/{keyId}`); schemas
  `AgentKey`, `CreateAgentKeyRequest`, `CreatedAgentKey`. The key opens the MCP endpoint `POST /api/v1/mcp`
  (JSON-RPC, outside this contract, `docs/agents/README.md`). Additive. Added before 0.10.0 was released.

## 0.9.0 - unreleased
### Added
- Query tuning assistant (ADR 0046, amends ADR 0027), off by default: `getAssistant` (`GET /assistant`),
  `createConversation` (`POST /projects/{projectId}/assistant/conversations`, optionally pinned to a problem),
  `getConversation` (`GET /assistant/conversations/{conversationId}`), `sendMessage`
  (`POST .../messages`) and `sendFeedback` (`PUT .../messages/{messageId}/feedback`); schemas `AssistantInfo`,
  `CreateConversationRequest`, `SendMessageRequest`, `FeedbackRequest`, `AssistantConversation`, `MessageExchange`,
  `AssistantMessage`, `AnswerSources`. While the assistant is off every one of them answers 404.
- Problem codes `ASSISTANT_INPUT_REFUSED` (422, with `reason`), `ASSISTANT_RATE_LIMITED` and
  `ASSISTANT_BUDGET_EXCEEDED` (429, with `retryAfterSeconds` and the `Retry-After` header) and
  `ASSISTANT_UNAVAILABLE` (503). Additive; existing clients need no change.

## 0.8.0 - unreleased
### Added
- `VerificationResult.plans` (schema `PlanPair`): every recorded plan before the change with the one at the same
  position after, with the statements explained (ADR 0043). For an N+1 fix this includes the child statement before
  and the batch after, which `planBefore`/`planAfter` never showed.
### Deprecated (2026-12-02)
- `VerificationResult.planBefore` and `planAfter`: they carry only the first recorded plan; use `plans`. Meaning
  unchanged.

## 0.7.0 - 2026-12-01
### Added
- `listScenarios` and `createScenario` (`GET`/`POST /suggestions/{suggestionId}/scenarios`, schemas `ScenarioList`,
  `ScenarioVersion`, `CreateScenarioRequest`): stored versions of a suggestion's verification scenario and the draft
  of its newest finished verification; a new version must pass the scenario schema and describe the suggestion's
  change (422 `INVALID_SCENARIO` with `scenarioErrors`; ADR 0042).
- `StartVerificationRequest.scenarioVersionId` (optional): run a stored version instead of the defaults; its runs,
  seeds and latency are used and `repetitions` is not.
- `VerificationResult.conditions.scenarioVersionId`: the version the replay ran, null for the defaults.
### Changed
- `VerificationResult.neutralLower`, `neutralUpper` and `cvLimit` are the values the verdict used, which a scenario
  may set; the platform defaults otherwise. Same fields and types.

## 0.6.1 - 2026-11-30
### Changed
- `ProblemDetail.noSuggestionReason` is filled: for a full scan without any suggestion it says why the analysis
  proposed no index (for example a `LIKE` pattern with a leading wildcard); it was documented as reserved and always
  null. Same field and type (migration V21 stores the reason with the evidence).
## 0.6.0 - 2026-11-30
### Added
- `setUserRoles` (`PUT /users/{userId}/roles`, schema `UserRolesRequest`): an administrator replaces the roles of an
  existing user; the user's sessions end when the roles change; the own account keeps ADMINISTRATOR (409
  `OWN_ACCOUNT`). Before, roles could only be set when the user was added (ADR 0038). Additive; existing clients need
  no change.

## 0.5.1 - 2026-11-30
### Changed
- `VariantStats.queriesPerRequest` of `getVerificationResult` is the number of statements one replayed request sends
  (one execution of the workload divided by its parameter sets), no longer the average statements per measured run,
  which grew with the repetitions inside a run. Same field and type; results stored without the needed evidence keep
  the old value. N+1 suggestions can now be verified, and their `queriesPerRequest` shows the drop from one statement
  per child row to one batch statement (ADR 0035).
- `VerificationResult.conditions.latencyMs` is the latency the replay applied: the server setting for N+1
  suggestions (default 0), 0 for index suggestions.

## 0.5.0 - unreleased
### Added
- `problemIds` on `SuggestionSummary` and `Suggestion`: every problem a suggestion addresses, the primary problem
  (`problemId`) first. The same index for several statement forms or endpoints is now one suggestion instead of one per
  problem (ADR 0034, defect E2E-6); `getProblem` lists it under each of these problems.
- `mergedIntoId` on `Suggestion`: the suggestion a duplicate was merged into by migration V20; null otherwise. Merged
  duplicates are left out of `listSuggestions` and of `getProblem`; `getSuggestion` and verification results still
  show them.
- Error code `SUGGESTION_MERGED` (409): `startVerification` and `decide` refuse a merged duplicate.

## 0.4.0 - 2026-11-27
### Added
- Error code `STATEMENT_CHANGES_DATA` (422): `startVerification` refuses a suggestion whose statement is not a read
  query (`changesData` is true) instead of queuing a job; before, only the web interface disabled the button (I-06).
  Clients that fall back on the HTTP status for unknown codes need no change.

## 0.3.1 - 2026-11-27
### Fixed
- `page` has the maximum 10 737 418 on every paged operation, so `page * size` cannot overflow; a larger value is a 422
  `VALIDATION_FAILED` (`OUT_OF_RANGE`) instead of a 500.

## 0.3.0 - 2026-11-27
Documentation release: the reference now describes what the service does, checked against real responses (#199).

### Added
- `x-qopt-roles` on every operation: who may call it (checked against the code by `OpenApiContractIT`).
- Responses the service always sent but the contract did not list: 400 `MALFORMED_REQUEST` and 415 on operations
  with a body, 406 and 500 on every operation, 401 and 403 on every operation (also the guest ones, for bearer tokens),
  422 on every operation with a path or query parameter.
- `instance` (RFC 9457) in `Problem`; the service always sent it.
- Examples for every request and response body, captured from the service (`docs/api/examples/`).
- Descriptions of every operation, parameter, schema and property; the error code table.

### Changed
- `security: []` on `listRoles` (it was always open to guests).
- Now required, because the service always sends them: `ProjectSummary.hasSnapshot`, `ProblemSummary.totalDurationMs`,
  `ProblemDetail.isReadQuery`, `Measurement.statementCount`, `VerificationResult.snapshotName`, `neutralLower`,
  `neutralUpper`, `cvLimit`.
- Now nullable, because the service already sent `null`: `Suggestion.diff` (inside a verification result),
  `VerificationResult.workload`, `planBefore`, `planAfter`. Clients that treated them as always present must handle
  `null`.
- `VerificationPatch` no longer declares `additionalProperties: false`: unknown members were always ignored.
- Corrected descriptions: there is no project membership (`listProjects` returns all projects); the problem list is
  filtered, searched and sorted by the server; `q` searches SQL, endpoint, class and method; `diff` is a list of added
  and removed lines; duplicate database copies are detected by content.

## 0.2.0 - 2026-11-25
The contract becomes the implemented API of `qopt-api` (ADR 0021).

### Added
- `POST /projects/{projectId}/analyses` (202) and `GET /projects/{projectId}/analyses/latest` for experiment scripts.
- Paging (`page`, `size`) and the `page` envelope on problems, suggestions, verifications and users.
- Error codes `MALFORMED_REQUEST` (400), `METHOD_NOT_ALLOWED` (405), `NOT_ACCEPTABLE` (406),
  `UNSUPPORTED_MEDIA_TYPE` (415); field validation answers 422 `VALIDATION_FAILED`.
- Bearer tokens of the Keycloak client `qopt-scripts` (security scheme `bearer`).

### Changed (breaking for the draft's clients)
- Sign-in through Keycloak (ADR 0019): `POST /session` and `DELETE /session` were removed; the browser signs in at
  `/oauth2/authorization/keycloak` and signs out with `POST /logout`.
- `POST /verifications/{id}/cancel` became `PATCH /verifications/{id}` with `{"status":"CANCELLED"}`.
- `POST /users/{id}/deactivate` became `PATCH /users/{id}` with `{"active":false}`.

## 0.1.0-draft - 2026-11-24
- First contract for the single page application, written from the screens of the UX specification (ADR 0011);
  served by a mock only.
- `GET /session` answers a guest with 204 instead of 401.
