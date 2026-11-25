# Keycloak realm `qopt` (step B7, realm part)

Realm configuration for ADR 0019 (Keycloak sign-in through a backend for frontend, authorization in the platform
database). This is the Keycloak side only; the Spring Security code (filter chains, `PlatformOidcUserService`,
`AdminBootstrap`, `KeycloakAdminClient`) came in B7 proper (`docs/backend/implementation-plan.md`; section 5 lists
what it implemented).

| File | Purpose |
|---|---|
| `deploy/keycloak/realm-qopt.json` | Realm export: clients, roles, password policy, brute-force detection. No human users, no secrets. |
| `deploy/keycloak/compose.keycloak.yml` | Keycloak 26.8.2 in production mode with the realm import and a throwaway PostgreSQL, for the check. |
| `deploy/keycloak/themes/qopt/login/` | Login theme `qopt`: keycloak.v2 templates with the SPA's colours, font and radii. |
| `scripts/keycloak/check-realm.sh` | Starts the compose file with generated secrets, checks the realm (82 checks), tears down. |

## 1. Version and sources

- **Keycloak 26.8.2** (image `keycloak/keycloak:26.8.2`, released 2026-11-05, pinned by digest
  `sha256:7e66a96e…38b3`). Docker Hub mirror of the official image; `quay.io` was not reachable from the build
  environment. 26.8.2 was the newest release on 2026-11-25.
- **How the property names were verified.** The Keycloak documentation site (www.keycloak.org) was not reachable from
  the environment in which this was built, so the names were checked against the pinned release itself:
  - server options: `kc.sh start --help` of the 26.8.2 image (`--hostname`, `--hostname-strict`, `--proxy-headers`
    with values `forwarded|xforwarded`, `--http-enabled`, `--health-enabled`, `--http-management-port` default 9000,
    `--import-realm` reading `data/import`, `--bootstrap-admin-username/password`);
  - realm and client fields: `RealmRepresentation` and `ClientRepresentation` of `@keycloak/keycloak-admin-client`
    26.8.2 (`passwordPolicy`, `bruteForceProtected`, `bruteForceStrategy`, `maxTemporaryLockouts`, `failureFactor`,
    …, `frontchannelLogout`, `serviceAccountsEnabled`);
  - attribute keys and identifiers: strings in the 26.8.2 server jars (`pkce.code.challenge.method`,
    `post.logout.redirect.uris`, `backchannel.logout.session.required`, password policies `notUsername`,
    `passwordHistory`, `hashAlgorithm`, hash provider `argon2`, mapper `oidc-usermodel-client-role-mapper`);
  - behaviour: `check-realm.sh` reads every setting back through the Admin REST API and exercises it (section 6).
  The owner or a later session should still compare this page with the 26.8 server guides once the site is reachable
  (`UNVERIFIED` against the written documentation; verified against the running release).

## 2. Clients

| Client | Type | Flows | Used by | Notes |
|---|---|---|---|---|
| `qopt-api` | confidential | authorization code + PKCE `S256` | `qopt-api` (`oauth2Login`, BFF) | Redirect URI and post-logout redirect URI from the environment. Front-channel logout off. Back-channel logout session flag on, URL not set (see 5). No direct access grants, no implicit flow, no service account, no web origins (the browser never calls Keycloak with CORS). |
| `qopt-scripts` | confidential | client credentials only | experiment scripts (`Authorization: Bearer` chain) | No realm-management roles. The platform maps the service-account subject to a `user_account` with roles (ADR 0019). |
| `qopt-api-admin` | confidential | client credentials only | `qopt-api` → Keycloak Admin API (SCR-13, first administrator) | realm-management `manage-users` and `view-users` only (the token also lists `query-users` and `query-groups`, composites of `view-users`). Scope `kc-admin-api` (see below). |
| `grafana` | confidential | authorization code + PKCE `S256` | Grafana generic OAuth (ADR 0023) | Client roles `grafana-admin`, `grafana-viewer`; mapper puts the user's roles of this client into the claim `grafana_roles` (ID token, access token, userinfo). |

All four clients have `fullScopeAllowed: false`: a token carries only roles that a client explicitly has in scope.
Keycloak 26.8 logs "Full scope allowed … is deprecated" otherwise. `qopt-api` therefore receives no role claims at
all; authorization stays in `user_role` (ADR 0019).

**Admin API audience (finding).** In 26.8 a client-credentials token with the right realm-management roles still gets
`401` from `/admin/realms/qopt/...` unless it carries the Admin API audience. The built-in client scope
`kc-admin-api` adds it (`oidc-admin-api-audience-mapper`); it is a default scope of `qopt-api-admin`. B7's
`KeycloakAdminClient` gets it with the plain client-credentials grant; no scope parameter is needed.

**Service-account role mapping.** The realm file contains one entry in `users`: `service-account-qopt-api-admin`
with `serviceAccountClientId`. It is not a person; a realm import can assign roles to a service account only this
way. `clientScopeMappings` puts the same two roles into the client's scope. `GET /users/count` returns 0 after import
(service accounts are not counted), which the check asserts.

## 3. Realm settings

| Setting | Value | Why |
|---|---|---|
| Password policy | `length(12) and notUsername and passwordHistory(3) and hashAlgorithm(argon2)` | ADR 0019; Argon2 set explicitly rather than relying on the default. |
| Brute-force detection | on, strategy `MULTIPLE`, 5 failures, wait 60 s doubling up to 15 min, failure window 12 h, no permanent lockout; quick-login rule: two failures within 1 s lock for 60 s | Closes ADR 0009's "no lockout" limitation without letting an attacker lock an account for good. |
| Registration | off | Accounts are created by an administrator (SCR-13); self sign-up has no platform row and would be refused anyway. |
| Reset password | on | Users can recover access; needs SMTP (open point below). |
| Verify e-mail | off (demo) | The demo has no mail server, and users do not register themselves: an administrator enters the address. B7 should create users with `emailVerified: true` through the Admin API, because `PlatformOidcUserService` links an existing account by e-mail only when Keycloak marks it verified (ADR 0019). Turn it on once SMTP exists. |
| `sslRequired` | `external` | TLS ends at Traefik; requests from private addresses (the proxy) are accepted over HTTP. |
| Login with e-mail | on; duplicate e-mails off; user name not editable | |
| Lifetimes | access token 5 min, SSO idle 30 min, SSO max 10 h | Tokens stay on the server; short access tokens limit the effect of a leak. |
| Events | login and admin events on, kept 30 days | Evidence for failed sign-ins and administrative changes. |
| Display name, theme | "Query Optimizer", login theme `qopt` | |

## 4. Secrets and configuration

**Choice: placeholder substitution at start-up import** (not a `kcadm` init script). Keycloak replaces `${VAR}`
placeholders with environment variables when it imports realm files at start-up (`--import-realm`). The check shows
it: the secret of every client equals the generated environment value, and the literal string
`${QOPT_SCRIPTS_CLIENT_SECRET}` is refused as a secret. One file and no second process to keep in step; an init
script would need the admin password inside another container and would have to be idempotent itself.

Consequences and safeguards:
- An unset variable would stay as literal text, e.g. a client secret `${GRAFANA_CLIENT_SECRET}`. Every variable in
  `compose.keycloak.yml` is `${VAR:?}`, so compose refuses to start instead (checked: `docker compose config` without
  variables fails with `required variable … is missing a value`). B13 must keep `:?` when it moves the service into
  `docker-compose.yml`.
- The import runs only when the realm does not exist (Keycloak logs `Strategy: IGNORE_EXISTING`). Changing a secret or
  a redirect URI in the environment later does **not** change an existing realm. Rotation: change the secret in the
  admin console or with `kcadm.sh`, then in the environment of the client service; or, in the demo, drop the
  `keycloak` database and import again.
- Do not export the realm from the admin console back into the repository: an export contains masked secrets and
  generated ids. Edit `realm-qopt.json` by hand and run the check.

| Variable | Used for |
|---|---|
| `KC_DB_PASSWORD` | Keycloak database user (the `keycloak` database of the shared PostgreSQL in B13). |
| `KC_HOSTNAME` | Public URL, e.g. `https://auth.example.org`; becomes the issuer `…/realms/qopt`. |
| `KC_BOOTSTRAP_ADMIN_USERNAME`, `KC_BOOTSTRAP_ADMIN_PASSWORD` | Temporary administrator of the `master` realm (set-up and checks). Not a platform user. |
| `QOPT_API_CLIENT_SECRET`, `QOPT_API_REDIRECT_URI`, `QOPT_API_POST_LOGOUT_REDIRECT_URI` | Client `qopt-api`. Redirect URI is `https://<app>/login/oauth2/code/keycloak` (Spring Security default for registration id `keycloak`). |
| `QOPT_SCRIPTS_CLIENT_SECRET` | Client `qopt-scripts`. |
| `QOPT_API_ADMIN_CLIENT_SECRET` | Client `qopt-api-admin`. |
| `GRAFANA_CLIENT_SECRET`, `GRAFANA_REDIRECT_URI`, `GRAFANA_POST_LOGOUT_REDIRECT_URI` | Client `grafana`. Redirect URI is `https://<grafana>/login/generic_oauth`. |
| `KC_HTTP_PORT` (optional) | Host port on 127.0.0.1, default 8080 (the check uses 18080). |

Generate secrets with `openssl rand -hex 32`. In production Coolify injects them (ADR 0025); none are committed
(`.env` is git-ignored).

## 5. How B7 uses the realm

- **Browser (BFF).** `spring.security.oauth2.client.registration.keycloak`: client `qopt-api`, secret from
  `QOPT_API_CLIENT_SECRET`, scope `openid,profile,email`, provider `issuer-uri` = `${KC_HOSTNAME}/realms/qopt`. Keycloak
  requires PKCE for this client (a request without `code_challenge` is answered with `error=invalid_request`), so B7
  must make Spring Security send it for a confidential client (`OAuth2AuthorizationRequestCustomizers.withPkce()` on
  the authorization request resolver, unless the Spring Security version of Boot 4 already does it by default; check
  in B7). Logout:
  `OidcClientInitiatedLogoutSuccessHandler` with `{baseUrl}/` as post-logout redirect (must equal
  `QOPT_API_POST_LOGOUT_REDIRECT_URI`). The ID token carries `sub`, `email`, `email_verified`, `preferred_username`,
  no roles.
- **Back-channel logout (optional).** If B7 enables Spring Security's OIDC back-channel logout
  (`oidcLogout().backChannel()`), set the client attribute `backchannel.logout.url` (e.g. through a new placeholder)
  to the back-channel endpoint of Spring Security (`/logout/connect/back-channel/{registrationId}` according to its
  reference documentation; confirm in B7). Not set now, because the endpoint does not exist yet.
- **Scripts.** Resource server with the same issuer. A `qopt-scripts` token has `azp = qopt-scripts`, `sub` = the
  service-account user id, no realm-management roles; the Bearer converter maps `sub` to a platform user.
- **Administration.** `keycloak-admin-client` with grant type client credentials, realm `qopt`, client
  `qopt-api-admin`. It may list, create, update and disable users (checked: `GET /users` 200), but not read clients
  (403) or realm settings.
- **Tests.** The Keycloak Testcontainer of B7 mounts `realm-qopt.json` and sets the same variables; the checks of
  section 6 are a ready list of assertions to port.

**What B7 implemented (2026-11-25; code in `qopt-api/.../security/`, description in `qopt-api/README.md`):**
- PKCE: Spring Security 7.1.2 (`DefaultOAuth2AuthorizationRequestResolver`) adds PKCE by default only for public
  clients or clients with `requireProofKey`, so `SecurityConfig` sets `OAuth2AuthorizationRequestCustomizers.withPkce()`.
  `BrowserSignInIT` checks `code_challenge_method=S256` and a 43-character challenge in the authorization request.
- Logout: `OidcClientInitiatedLogoutSuccessHandler` with `{baseUrl}/`; the test follows Keycloak's end-session
  redirect back to `{baseUrl}/` and sees the login form again at the next sign-in.
- Back-channel logout: not enabled; `backchannel.logout.url` stays unset.
- Users created through the Admin API (first administrator) have `emailVerified: true` and a temporary password.
- Bearer: only tokens with `azp = qopt-scripts` are accepted; a `qopt-api-admin` token gets 401.
- Tests: `qopt-api/src/test/.../testsupport/IdentityProvider` starts `keycloak/keycloak:26.8.2` with this realm file
  (copied to the test class path by the Maven build) and the theme.
- **Two addresses (B12).** `qopt-api` does not use OpenID discovery (`IdentityProviderConfig`, `OidcProperties`):
  the authorization and end-session endpoints are on the browser address `QOPT_OIDC_ISSUER_URI`
  (`.../protocol/openid-connect/auth`, `.../logout`); token, JWK set and user-info calls go to `QOPT_KEYCLOAK_URL` plus
  the issuer's path (`http://keycloak:8080/realms/qopt/...` in Docker Compose); ID tokens and Bearer tokens must carry
  the browser issuer as `iss`. Keycloak issues tokens with the `KC_HOSTNAME` issuer on either address. In production
  both may be the public address (empty `QOPT_KEYCLOAK_URL`). The Testcontainer runs with `KC_HOSTNAME` on the
  unresolvable host `keycloak.invalid` and `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`; only the test browser maps that
  host to `localhost`, so every sign-in IT shows that the service never calls the browser address.

## 6. Check (`scripts/keycloak/check-realm.sh`)

Needs Docker with compose, `curl`, `jq`, `openssl`. Run from the repository root:

```bash
scripts/keycloak/check-realm.sh            # about 1 minute; exit 0 when all checks pass
KEEP=1 scripts/keycloak/check-realm.sh     # leave the containers running (prints the env file)
```

What it checks (82 checks): start-up import of realm `qopt` and readiness (`/health/ready` on management port
9000, not published); client-credentials tokens for `qopt-scripts` (issuer, `azp`, no admin roles) and
`qopt-api-admin` (exact realm-management roles, Admin API audience, may list users, may not read clients); wrong and
literal-placeholder secrets refused; no client-credentials grant for `qopt-api`; every realm setting of section 3 and
every client property of section 2 read back as the bootstrap administrator; each client secret equals its
environment value; zero users after import. Then on a throwaway user: 11-character password and password = user name
refused, valid password accepted, reuse refused (history), stored credential algorithm `argon2`; authorization request
without PKCE and with an unregistered redirect URI refused; login page title "Sign in to Query Optimizer", theme
stylesheet, password-reset link, no registration link; full sign-in with PKCE returning a code, the code refused with
a wrong verifier, a second code redeemed for tokens (subject, e-mail, no roles); Grafana sign-in with the role
`grafana-viewer` in `grafana_roles`; four wrong passwords (1.2 s apart) do not lock, the fifth does, and the correct
password is then refused.

Result on 2026-11-25 (five consecutive runs, each on a fresh stack): all 82 checks passed; Keycloak healthy 26-32 s after
start; memory after the checks about 650-700 MiB of the 1 GiB limit (one sample per run, `docker stats`; the
ADR 0019 estimate was 0.7 GB).

## 7. Login theme

`deploy/keycloak/themes/qopt/login/`: parent `keycloak.v2` (PatternFly 5 templates, kept unchanged), plus
`css/qopt.css` with the colours of `qopt-web/src/shared/styles/tokens.css` (Light and Dark), the Geist font (OFL,
licence file next to it), the SPA's control and card radii and focus ring; the Keycloak logo and background picture are
replaced by the product name "Query Optimizer" on a plain page. Change colours in `tokens.css` and `qopt.css` together.
keycloak.v2 forces the header colour with `!important`, so `qopt.css` does the same for that one rule.

Screenshots: `docs/backend/keycloak/login-light.png`, `login-dark.png`, `login-phone.png` (390 px).

Theme changes need a **new** container, not a restart: Keycloak keeps gzip copies of theme files in `data/tmp`, which
survive a restart.

## 8. Open points

- **SMTP.** Reset password is on but no mail server is configured, so the e-mail cannot be sent in the demo. B13/B16:
  add `smtpServer` (placeholders) or configure it in the admin console, then consider turning on verify e-mail.
- **Optimized start.** The compose file uses `start` (Keycloak builds its configuration at each start, a few seconds).
  B13 can build a custom image with `kc.sh build` and the theme, then run `start --optimized`.
- **Direct exposure.** `KC_PROXY_HEADERS=xforwarded` trusts `X-Forwarded-*`; Keycloak must be reachable only through
  Traefik. The compose file binds the port to 127.0.0.1.
- **Bootstrap administrator.** It stays in the `master` realm; B16 should replace it with a permanent administrator
  and delete the temporary one.
- **Throwaway database.** The check uses PostgreSQL 17.12; the platform stack uses 18.0, where B13 creates the
  `keycloak` database and role (pulling 18.0 was rate-limited by Docker Hub during this work).
