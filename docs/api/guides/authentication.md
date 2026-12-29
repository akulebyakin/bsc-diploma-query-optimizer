# Authentication and authorization

How clients prove who they are, how long that lasts, what each role may do, and what to watch out for. Decisions:
ADR 0019 (Keycloak with a backend for frontend), ADR 0022 (sessions in Redis); realm settings:
[`docs/backend/keycloak.md`](../../backend/keycloak.md).

## 1. Three ways in
| | Browser (the web interface) | Scripts and other programs | AI agents (MCP, ADR 0063) |
|---|---|---|---|
| Credential the client holds | Session cookie `SESSION` | Access token (JWT) of the Keycloak client `qopt-scripts` | Agent key `qak_...` from the profile page |
| How it is obtained | OpenID Connect sign-in at Keycloak, handled by `qopt-api` (authorization code with PKCE) | OAuth 2.0 client credentials grant at Keycloak | `createAgentKey`, shown once; the platform keeps its SHA-256 digest |
| Sent as | Cookie, automatically, same origin only | `Authorization: Bearer <access-token>` | `Authorization: Bearer qak_...`, only to `POST /api/v1/mcp` |
| CSRF token on POST and PATCH | Yes, `X-XSRF-TOKEN` | No | No |
| Acts as | The signed-in person's platform account | The platform account configured in `QOPT_SCRIPTS_ACCOUNT_EMAIL` | The key's owner, in one project; scope `READ` or `VERIFY` |
| Lifetime | 30 minutes without a request (`QOPT_SESSION_TIMEOUT`) | 5 minutes, no refresh token | 90 days, revocable at once |

In all cases authorization is decided by the platform database, not by claims in a token: Keycloak proves the
identity, `user_role` holds the roles (section 5).

## 2. Browser sign-in (backend for frontend)
`qopt-api` is a confidential OAuth 2.0 client of Keycloak. The browser never sees an access, refresh or ID token; it
only gets the `SESSION` cookie, so a script injected into the page cannot steal a token.

```mermaid
sequenceDiagram
  autonumber
  actor U as User
  participant B as Browser (SPA)
  participant A as qopt-api
  participant K as Keycloak (realm qopt)
  participant DB as Platform database
  B->>A: GET /api/v1/session
  A-->>B: 204 (guest)
  U->>B: Sign in
  B->>A: GET /oauth2/authorization/keycloak (full page)
  A-->>B: 302 to Keycloak with state and PKCE code_challenge (S256)
  B->>K: Login form, password (Argon2 hash, brute-force protection)
  K-->>B: 302 back to qopt-api with code
  B->>A: GET /login/oauth2/code/keycloak?code&state
  A->>K: Token request with code, code_verifier and client secret (back channel)
  K-->>A: ID token and access token
  A->>DB: Find the platform account by Keycloak subject or verified e-mail, active?
  opt no account, e-mail free (self sign-up, ADR 0067)
    A->>DB: Create the account with role DEVELOPER, linked by subject
  end
  alt account active
    A-->>B: 302 to the saved page, Set-Cookie SESSION (HttpOnly, Secure, SameSite=Lax) and XSRF-TOKEN
  else deactivated, or e-mail taken by another account
    A-->>B: 302 /sign-in?error=UNAUTHENTICATED or ACCOUNT_DEACTIVATED
  end
  B->>A: API requests with the cookie, X-XSRF-TOKEN on POST and PATCH
```

- **Session.** Stored in Redis (`qopt-api` can restart without signing everyone out) and ended after 30 minutes
  without a request. The session does not depend on the Keycloak access token after sign-in; the account is read from
  the database on every request, so a role change applies at once.
- **Sign-out.** `POST /logout` as a form with `_csrf` set to the `XSRF-TOKEN` value. `qopt-api` ends the session and
  the Keycloak session (OpenID Connect RP-initiated logout) and returns to the application.
- **Keycloak session.** Idle 30 minutes, at most 10 hours (realm settings); after it ends, the next sign-in asks for
  the password again.
- **Self sign-up (ADR 0067).** "Register" on the Keycloak login page creates a Keycloak user; its first sign-in
  creates the platform account with `QOPT_SIGN_UP_ROLE` (default `DEVELOPER`, empty = off). Administrators see it in
  `listUsers` and change its roles or deactivate it.
- **Refused accounts.** A deactivated account, or a Keycloak user whose e-mail belongs to another platform account
  (unverified e-mail or other subject), is not signed in; the browser lands on `/sign-in?error=<code>` and no session
  is created.

## 3. Scripts (client credentials)
```mermaid
sequenceDiagram
  autonumber
  participant S as Script
  participant K as Keycloak (realm qopt)
  participant A as qopt-api
  participant DB as Platform database
  S->>K: POST /realms/qopt/protocol/openid-connect/token<br/>grant_type=client_credentials, client_id=qopt-scripts, client_secret
  K-->>S: access_token (JWT, expires_in 300)
  S->>A: GET /api/v1/projects, Authorization: Bearer access_token
  A->>K: JWK set (cached) to check the signature
  A->>A: Check issuer, expiry and azp = qopt-scripts
  A->>DB: Account of QOPT_SCRIPTS_ACCOUNT_EMAIL (also if a person is linked to it), active?
  A-->>S: 200, or 401 UNAUTHENTICATED / 403 ACCOUNT_DEACTIVATED
```

- Only tokens issued to `qopt-scripts` are accepted (`azp` claim); a token of another client gets 401.
- The token acts as one platform account. Give that account only the roles the script needs.
- `startAnalysis` is also allowed for any `qopt-scripts` token, whatever the account's roles (experiment scripts).
- No session is created and no CSRF token is needed: the token is sent explicitly, never by a browser on its own.
- With a bearer header present, even `GET /session` and `GET /roles` need a valid token.

The commands are in [Getting started](getting-started.md), section 2.

## 4. Token and session lifetimes
| Item | Lifetime | Set in | After it ends |
|---|---|---|---|
| Access token (both clients) | 5 minutes | realm `accessTokenLifespan` = 300 | Scripts: request a new token (no refresh token for client credentials). Browser: not used after sign-in |
| `SESSION` cookie | 30 minutes without a request | `QOPT_SESSION_TIMEOUT` of `qopt-api` (default `30m`) | 401 `UNAUTHENTICATED`; the SPA opens its sign-in page |
| Keycloak SSO session | idle 30 minutes, at most 10 hours | realm `ssoSessionIdleTimeout`, `ssoSessionMaxLifespan` | Password asked again at the next sign-in |
| Project access key | until replaced | `POST /projects/{projectId}/access-key` | Collector batches get 401 at `qopt-ingest` |

A script that runs longer than 5 minutes fetches a new token before each call or when it gets 401; it must not retry
the same token.

## 5. Roles and what each may call
Four roles (table `role`, `GET /roles`); a user may have several, and rights add up. Every operation on a
project also needs access to that project ([ADR 0073](../../decisions/0073-project-members.md)):

| Caller | Opens the project | Replaces the key, chooses members |
|---|---|---|
| Owner (registered it) | yes | yes |
| Member | yes | 403 `FORBIDDEN` |
| ADMINISTRATOR | yes, every project | yes |
| Any token of `qopt-scripts` | yes, every project | as its account |
| Anybody else | 404 `NOT_FOUND`, like an unknown id | 404 |

The column "Guest" means no sign-in is needed. This table is generated from
`x-qopt-roles` of [`openapi.yaml`](../openapi.yaml), which `OpenApiContractIT` compares with the checks in the code;
`RolesTableTest` keeps this page equal to the contract.

| Operation | Method and path | Guest | DEVELOPER | TECH_LEAD | DBA | ADMINISTRATOR |
|---|---|---|---|---|---|---|
| `getSession` | `GET /session` | yes | yes | yes | yes | yes |
| `getProfile` | `GET /profile` | - | yes | yes | yes | yes |
| `updateProfile` | `PATCH /profile` | - | yes | yes | yes | yes |
| `listAgentKeys` | `GET /profile/agent-keys` | - | yes | yes | yes | yes |
| `createAgentKey` | `POST /profile/agent-keys` | - | yes | yes | yes | yes |
| `revokeAgentKey` | `DELETE /profile/agent-keys/{keyId}` | - | yes | yes | yes | yes |
| `listProjects` | `GET /projects` | - | yes | yes | yes | yes |
| `registerProject` | `POST /projects` | - | yes | yes | yes | yes |
| `getProject` | `GET /projects/{projectId}` | - | yes | yes | yes | yes |
| `getConnection` | `GET /projects/{projectId}/connection` | - | yes | yes | yes | yes |
| `getLiveIngest` | `GET /projects/{projectId}/live` | - | yes | yes | yes | yes |
| `streamLiveIngest` | `GET /projects/{projectId}/live/stream` | - | yes | yes | yes | yes |
| `getEndpointAnalytics` | `GET /projects/{projectId}/live/analytics` | - | yes | yes | yes | yes |
| `getQueryStatistics` | `GET /projects/{projectId}/live/query-statistics` | - | yes | yes | yes | yes |
| `getRunQueries` | `GET /projects/{projectId}/live/queries` | - | yes | yes | yes | yes |
| `listVersions` | `GET /projects/{projectId}/versions` | - | yes | yes | yes | yes |
| `compareVersions` | `GET /projects/{projectId}/version-comparison` | - | yes | yes | yes | yes |
| `listVersionTests` | `GET /projects/{projectId}/version-tests` | - | yes | yes | yes | yes |
| `getVersionTests` | `GET /projects/{projectId}/version-tests/result` | - | yes | yes | yes | yes |
| `createAccessKey` | `POST /projects/{projectId}/access-key` | - | yes | yes | yes | yes |
| `listMembers` | `GET /projects/{projectId}/members` | - | yes | yes | yes | yes |
| `addMember` | `POST /projects/{projectId}/members` | - | yes | yes | yes | yes |
| `removeMember` | `DELETE /projects/{projectId}/members/{userId}` | - | yes | yes | yes | yes |
| `startAnalysis` ¹ | `POST /projects/{projectId}/analyses` | - | - | - | - | yes |
| `getLatestAnalysis` | `GET /projects/{projectId}/analyses/latest` | - | yes | yes | yes | yes |
| `listEndpoints` | `GET /projects/{projectId}/endpoints` | - | yes | yes | yes | yes |
| `listProblems` | `GET /projects/{projectId}/problems` | - | yes | yes | yes | yes |
| `getProblem` | `GET /problems/{problemId}` | - | yes | yes | yes | yes |
| `getCodePlace` | `GET /problems/{problemId}/code-place` | - | yes | yes | yes | yes |
| `markWontFix` | `PUT /problems/{problemId}/wont-fix` | - | - | yes | - | - |
| `clearWontFix` | `DELETE /problems/{problemId}/wont-fix` | - | - | yes | - | - |
| `listSuggestions` | `GET /projects/{projectId}/suggestions` | - | yes | yes | yes | yes |
| `getSuggestion` | `GET /suggestions/{suggestionId}` | - | yes | yes | yes | yes |
| `decide` | `POST /suggestions/{suggestionId}/decision` | - | - | yes | - | - |
| `getFixPlan` | `GET /projects/{projectId}/fix-plan` | - | yes | yes | yes | yes |
| `addPlannedFix` | `POST /projects/{projectId}/fix-plan/fixes` | - | yes | yes | yes | - |
| `removePlannedFix` | `DELETE /projects/{projectId}/fix-plan/fixes/{fixId}` | - | yes | yes | yes | - |
| `markCodeChanged` | `POST /projects/{projectId}/fix-plan/code-changed` | - | yes | yes | yes | - |
| `undoCodeChanged` | `DELETE /projects/{projectId}/fix-plan/fixes/{fixId}/code-changed` | - | yes | yes | yes | - |
| `setApplicationUrl` | `PUT /projects/{projectId}/fix-plan/application-url` | - | yes | yes | yes | - |
| `createPullRequest` | `POST /projects/{projectId}/fix-plan/pull-request` | - | yes | yes | yes | - |
| `getRepository` | `GET /projects/{projectId}/repository` | - | yes | yes | yes | yes |
| `connectRepository` | `PUT /projects/{projectId}/repository` | - | yes | yes | yes | yes |
| `disconnectRepository` | `DELETE /projects/{projectId}/repository` | - | yes | yes | yes | yes |
| `registerGitHubApp` | `POST /projects/{projectId}/repository/github-app` | - | - | - | - | yes |
| `signInToGitHub` | `POST /projects/{projectId}/repository/github-sign-in` | - | yes | yes | yes | yes |
| `listRepositoryChoices` | `GET /projects/{projectId}/repository/choices` | - | yes | yes | yes | yes |
| `addWorkflow` | `POST /projects/{projectId}/repository/workflow` | - | yes | yes | yes | yes |
| `returnFromGitHub` | `GET /github/callback` | - | yes | yes | yes | yes |
| `getVerificationOptions` | `GET /suggestions/{suggestionId}/verification-options` | - | yes | yes | yes | yes |
| `listScenarios` | `GET /suggestions/{suggestionId}/scenarios` | - | yes | yes | yes | yes |
| `createScenario` | `POST /suggestions/{suggestionId}/scenarios` | - | yes | yes | yes | - |
| `startVerification` | `POST /suggestions/{suggestionId}/verifications` | - | yes | yes | yes | - |
| `listVerifications` | `GET /projects/{projectId}/verifications` | - | yes | yes | yes | yes |
| `getVerification` | `GET /verifications/{verificationId}` | - | yes | yes | yes | yes |
| `cancelVerification` | `PATCH /verifications/{verificationId}` | - | yes | yes | yes | - |
| `getVerificationResult` | `GET /verifications/{verificationId}/result` | - | yes | yes | yes | yes |
| `listSnapshots` | `GET /projects/{projectId}/snapshots` | - | yes | yes | yes | yes |
| `addSnapshot` | `POST /projects/{projectId}/snapshots` | - | - | - | yes | yes |
| `deleteSnapshot` | `DELETE /projects/{projectId}/snapshots/{snapshotId}` | - | - | - | yes | yes |
| `createSnapshotUpload` | `POST /projects/{projectId}/snapshot-uploads` | - | - | - | yes | yes |
| `uploadSnapshotPart` | `PUT /projects/{projectId}/snapshot-uploads/{uploadId}` | - | - | - | yes | yes |
| `cancelSnapshotUpload` | `DELETE /projects/{projectId}/snapshot-uploads/{uploadId}` | - | - | - | yes | yes |
| `completeSnapshotUpload` | `POST /projects/{projectId}/snapshot-uploads/{uploadId}/complete` | - | - | - | yes | yes |
| `listUsers` | `GET /users` | - | - | - | - | yes |
| `addUser` | `POST /users` | - | - | - | - | yes |
| `deactivateUser` | `PATCH /users/{userId}` | - | - | - | - | yes |
| `setUserRoles` | `PUT /users/{userId}/roles` | - | - | - | - | yes |
| `listRoles` | `GET /roles` | yes | yes | yes | yes | yes |
| `listProblemTypes` | `GET /problem-types` | yes | yes | yes | yes | yes |
| `getAssistant` | `GET /assistant` | - | yes | yes | yes | yes |
| `createConversation` | `POST /projects/{projectId}/assistant/conversations` | - | yes | yes | yes | yes |
| `getConversation` | `GET /assistant/conversations/{conversationId}` | - | yes | yes | yes | yes |
| `sendMessage` | `POST /assistant/conversations/{conversationId}/messages` | - | yes | yes | yes | yes |
| `sendFeedback` | `PUT /assistant/conversations/{conversationId}/messages/{messageId}/feedback` | - | yes | yes | yes | yes |
| `getAssistantSettings` | `GET /assistant/settings` | - | - | - | - | yes |
| `saveAssistantModel` | `PUT /assistant/settings/{slotId}` | - | - | - | - | yes |
| `removeAssistantModel` | `DELETE /assistant/settings/{slotId}` | - | - | - | - | yes |
| `testAssistantModel` | `POST /assistant/settings/{slotId}/test` | - | - | - | - | yes |

¹ Also allowed for any token of the client `qopt-scripts` (experiment scripts), whatever the roles of its account.

Rules beyond the role:
- `cancelVerification`: DEVELOPER and DBA may cancel only verifications they started; TECH_LEAD may cancel any.
- `decide`: ACCEPT needs the verdict IMPROVES.
- `deactivateUser`: not the own account.
- Assistant operations (ADR 0046): all answer 404 while the assistant is off; a conversation is visible only to the
  user who started it.
- `setUserRoles`: the own account keeps ADMINISTRATOR; the user's sessions end when the roles change, so the new
  roles apply from the next sign-in (a bearer token gets them on its next request).
- A user without any role gets 403 `FORBIDDEN` everywhere except the guest operations.

## 6. Errors of authentication and authorization
| Status | Code | When | What the client does |
|---|---|---|---|
| 401 | `UNAUTHENTICATED` | No cookie or session ended; bearer token missing, expired, badly signed or of another client | Browser: open the sign-in page. Script: get a new token, then retry once |
| 403 | `FORBIDDEN` | Role missing, not the owner of the project, not the own verification, or CSRF token missing on POST/PATCH | Do not retry; show "not allowed" or ask an administrator for the role. For a CSRF failure, read the `XSRF-TOKEN` cookie again |
| 403 | `ACCOUNT_DEACTIVATED` | Bearer token of a deactivated account | Stop; an administrator must reactivate the account (not possible in the API yet) |

Examples: [401](../examples/getProject/401-not-signed-in.json), [403](../examples/createAccessKey/403-not-the-owner.json).
All codes: [Errors](../reference/errors.md).

## 7. Security warnings
- **Keep client secrets on the server.** The `qopt-scripts` secret belongs in a script's secret store or environment,
  never in browser code, a repository, a ticket or a log. Anyone with it acts as the scripts account.
- **Project access keys are secrets.** They are shown once (`Cache-Control: no-store`) and stored only as a SHA-256
  digest. Put them in the application's secret store; replace a leaked key with `POST
  /projects/{projectId}/access-key` at once (the old key stops working, and `qopt-ingest` drops its cached digest).
- **Do not log tokens or keys.** Log the `reference` or `X-Trace-Id` of a failed request instead.
- **Use HTTPS outside a developer machine.** Keycloak requires TLS for external requests (`sslRequired: external`);
  the session and CSRF cookies are `Secure` by default (`QOPT_COOKIE_SECURE=false` is meant for the local stack only).
- **Least privilege.** Give the scripts account the roles the script needs, not ADMINISTRATOR by habit.
- **Temporary passwords.** `addUser` sends the first password to Keycloak only; Keycloak asks for a new one at the
  first sign-in and enforces the password policy (at least 7 characters with a Latin letter and a symbol, not the user name, not one of the last 3).
- **Brute force.** Keycloak locks an account for 60 seconds after 5 failed sign-ins, doubling up to 15 minutes; there
  is no permanent lockout. The platform API itself has no rate limit ([Caching and rate limits](../reference/caching-and-rate-limits.md)).
- **Deactivation is immediate.** `deactivateUser` disables the Keycloak account, ends the user's sessions and makes
  bearer tokens of that account fail with 403.
