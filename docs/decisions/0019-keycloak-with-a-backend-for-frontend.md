# ADR 0019: Keycloak sign-in through a backend for frontend; authorization in the platform database

- Status: accepted (owner, 2026-11-25)
- Date: 2026-11-25
- Deciders: owner; architecture role
- Supersedes ADR 0009 (form sign-in with platform passwords; HTTP Basic for scripts).

## Context
The SPA (ADR 0011) talks to the JSON API. ADR 0009 used Spring Security form login with bcrypt hashes in
`user_account`, HTTP Basic for experiment scripts, and had no lockout after failed attempts. The owner wants OAuth 2.0
with Keycloak and Spring Security. The criterion forbids hand-rolled cryptography or JWT handling and penalises weak
hashing. The UX specification defines four roles whose rights add up (section 3.3) and an administration screen
(SCR-13) that manages users and roles.

## Options
Where the tokens live:

| Criterion | A. Backend for frontend: `qopt-api` is the OAuth client | B. The SPA holds tokens, API is a resource server |
|---|---|---|
| Tokens reachable by JavaScript (XSS) | No | Yes |
| SPA and contract changes | Small (session cookie and CSRF stay) | Token storage and refresh, Bearer scheme |
| Needs a session store | Yes (Redis, ADR 0022) | No |

Where roles live:

| Criterion | A. Keycloak authenticates, the platform database authorizes | B. Keycloak realm roles, copied into `user_role` |
|---|---|---|
| Sources of truth | One (`user_role`) | Two |
| SCR-13 role management | Unchanged, in the platform | Through the Keycloak Admin API |
| Documented schema | Stays meaningful | `user_role` becomes a cache |

## Decision
Backend for frontend and roles in the platform database (A and A).
- Keycloak (open source) in the stack, own database `keycloak` in the same PostgreSQL, realm `qopt` exported to
  `deploy/keycloak/realm-qopt.json` without secrets. The realm sets the password policy (length, not the user name,
  history), the hash algorithm Argon2 explicitly (not relying on the default), and brute-force detection.
- Clients: `qopt-api` (confidential, authorization code with PKCE), `qopt-scripts` (client credentials, experiment
  scripts), `qopt-api-admin` (client credentials, realm-management `manage-users` only), `grafana` (ADR 0023).
  Client secrets come from environment variables.
- Browser: Spring Security `oauth2Login` in `qopt-api`; session in Redis; cookie `SESSION` HttpOnly, Secure,
  SameSite=Lax; CSRF token in cookie `XSRF-TOKEN` and header `X-XSRF-TOKEN`; requests under `/api/**` without a session
  get `401 application/problem+json` (code `UNAUTHENTICATED`), and the SPA navigates to
  `/oauth2/authorization/keycloak`; logout is OIDC RP-initiated logout. Access and refresh tokens stay on the server.
- Scripts: a second filter chain for requests with `Authorization: Bearer`: JWT resource server with the realm issuer.
- Platform account: `PlatformOidcUserService` finds `user_account` by `idp_subject` (migration V16); if none, it links
  the account with the same e-mail once, only when Keycloak marks the e-mail verified; unknown or inactive accounts are
  refused (`ACCOUNT_DEACTIVATED`, or not provisioned). Authorities come from `user_role`. `last_login_at` is updated.
- Administration (SCR-13): creating a user creates the Keycloak user (Admin API through `keycloak-admin-client`,
  required action "update password") and the platform row with roles; deactivating disables both.
- First administrator: at start-up, if no active administrator exists, `qopt-api` creates one from
  `QOPT_ADMIN_USER` and `QOPT_ADMIN_PASSWORD` (Keycloak user with a temporary password, platform row with
  `ADMINISTRATOR`; since ADR 0074 with all four roles).
- Roles: enum `Role` and authority constants `Roles`; method security with the rules of UX specification 3.3.
- Ingest keeps project keys (ADR 0007): the collector runs inside users' applications, where a Keycloak client per
  project would be a burden.
- `user_account.password_hash` becomes nullable (V16) and is removed by a later migration once no account uses it.

## Consequences
- No password hashing, token parsing or signature checking in our code; all of it is in Keycloak and Spring Security.
- Lockout after failed attempts now exists (Keycloak brute-force detection).
- SCR-01 is replaced by the Keycloak login page with a theme close to the SPA; the UX specification messages V-01 to
  V-03, ERR-01 and ERR-02 are shown by Keycloak's own texts. `POST /session` and `DELETE /session` leave the contract;
  `GET /session` stays.
- Keycloak adds about 0.7 GB of memory (estimate) and one more container to operate.
- Integration tests use a Keycloak Testcontainer with the realm export.
- ADR 0009's three filter chains become two in `qopt-api` (browser, Bearer) plus the key filter in `qopt-ingest`.
