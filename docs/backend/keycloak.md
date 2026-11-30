# Keycloak realm `qopt` (step B7, realm part)

Realm configuration for ADR 0019 (sign-in through Keycloak via a backend for frontend, authorization in the platform
database). The Spring Security side is in `qopt-api/.../security/` (section 5).

| File | Purpose |
|---|---|
| `deploy/keycloak/realm-qopt.json` | Realm export: clients, roles, password policy, brute-force detection. No human users, no secrets. |
| `deploy/keycloak/compose.keycloak.yml` | Keycloak in production mode with the realm import and a throwaway PostgreSQL, for the check. |
| `deploy/keycloak/themes/qopt/login/` | Login theme `qopt` with the SPA's look. |
| `scripts/keycloak/check-realm.sh` | Starts the compose file with generated secrets, runs 82 checks, tears down. |

## 1. Version and sources
- **Keycloak 26.8.2** (`keycloak/keycloak:26.8.2`, released 2026-11-05, pinned by digest `sha256:7e66a96e…38b3`;
  newest release on 2026-11-25). Docker Hub mirror, because `quay.io` was not reachable.
- The documentation site was not reachable either, so property names were verified against the pinned release:
  `kc.sh start --help` (server options), `RealmRepresentation`/`ClientRepresentation` of
  `@keycloak/keycloak-admin-client` 26.8.2 (realm and client fields), strings in the server jars (attribute keys,
  policies, `argon2`, mapper ids), and `check-realm.sh` reading every setting back (section 6).
- Status: verified against the running release, `UNVERIFIED` against the written 26.8 guides; compare once reachable.

## 2. Clients

| Client | Flows | Used by | Notes |
|---|---|---|---|
| `qopt-api` | authorization code + PKCE `S256` | `qopt-api` (BFF) | Redirect and post-logout URIs from the environment. No direct grants, implicit flow, service account or web origins. Front-channel logout off. |
| `qopt-scripts` | client credentials | experiment scripts (Bearer) | No realm-management roles; the platform maps its subject to a `user_account` (ADR 0019, 0037). |
| `qopt-api-admin` | client credentials | `qopt-api` → Admin API (SCR-13, first administrator) | Only `manage-users` and `view-users`; default scope `kc-admin-api`. |
| `grafana` | authorization code + PKCE `S256` | Grafana (ADR 0023) | Roles `grafana-admin`, `grafana-viewer` in the claim `grafana_roles`. |

All clients are confidential and have `fullScopeAllowed: false`, so `qopt-api` receives no role claims; authorization
stays in `user_role`.

- **Admin API audience (finding).** In 26.8 a client-credentials token with the right roles still gets `401` from
  `/admin/realms/qopt/...` without the Admin API audience. The built-in scope `kc-admin-api` adds it; no scope
  parameter is needed in the request.
- **Service-account roles.** The only entry in `users` is `service-account-qopt-api-admin`: a realm import can assign
  roles to a service account only this way. It is not counted by `GET /users/count` (0 after import).

## 3. Realm settings

| Setting | Value | Why |
|---|---|---|
| Password policy | `length(12) and notUsername and passwordHistory(3) and hashAlgorithm(argon2)` | ADR 0019; Argon2 explicit |
| Brute-force detection | strategy `MULTIPLE`, 5 failures, wait 60 s doubling up to 15 min, window 12 h, no permanent lockout; 2 failures within 1 s lock 60 s | closes ADR 0009's "no lockout" without permanent lock-out |
| Registration | off | accounts are created by an administrator (SCR-13) |
| Reset password | on | needs SMTP (section 8) |
| Verify e-mail | off | no mail server in the demo; the Admin API creates users with `emailVerified: true` |
| `sslRequired` | `external` | TLS ends at Traefik |
| Login with e-mail | on; no duplicate e-mails; user name not editable | |
| Lifetimes | access token 5 min, SSO idle 30 min, SSO max 10 h | tokens stay on the server; short tokens limit a leak |
| Events | login and admin events, 30 days | evidence of failed sign-ins and admin changes |
| Display name, theme | "Query Optimizer", `qopt` | |

## 4. Secrets and configuration
**Choice: placeholder substitution at start-up import** (not a `kcadm` init script). Keycloak replaces `${VAR}` in the
realm file with environment variables on `--import-realm`. One file, no second process holding the admin password.

- Every variable in `compose.keycloak.yml` is `${VAR:?}`, so compose refuses to start when one is unset instead of
  importing a literal `${...}` secret. Keep `:?` in any other compose file.
- The import runs only if the realm does not exist (`IGNORE_EXISTING`). Changing the environment later does **not**
  change the realm: rotate secrets in the admin console or with `kcadm.sh`, then in the client service; in the demo,
  drop the `keycloak` database and import again.
- Do not export the realm back into the repository (masked secrets, generated ids). Edit `realm-qopt.json` by hand
  and run the check.

| Variable | Used for |
|---|---|
| `KC_DB_PASSWORD` | Keycloak database user |
| `KC_HOSTNAME` | Public URL; issuer `…/realms/qopt` |
| `KC_BOOTSTRAP_ADMIN_USERNAME`, `KC_BOOTSTRAP_ADMIN_PASSWORD` | Temporary `master` administrator (not a platform user) |
| `QOPT_API_CLIENT_SECRET`, `QOPT_API_REDIRECT_URI`, `QOPT_API_POST_LOGOUT_REDIRECT_URI` | Client `qopt-api`; redirect `https://<app>/login/oauth2/code/keycloak` |
| `QOPT_SCRIPTS_CLIENT_SECRET`, `QOPT_API_ADMIN_CLIENT_SECRET` | Clients `qopt-scripts`, `qopt-api-admin` |
| `GRAFANA_CLIENT_SECRET`, `GRAFANA_REDIRECT_URI`, `GRAFANA_POST_LOGOUT_REDIRECT_URI` | Client `grafana`; redirect `https://<grafana>/login/generic_oauth` |
| `KC_HTTP_PORT` (optional) | Host port on 127.0.0.1, default 8080 (check: 18080) |

Generate secrets with `openssl rand -hex 32`. In production Coolify injects them (ADR 0025); `.env` is git-ignored.

## 5. How `qopt-api` uses the realm
Code in `qopt-api/.../security/`, description in `qopt-api/README.md` (state of 2026-11-25).

- **Browser (BFF).** Registration `keycloak`, client `qopt-api`, scope `openid,profile,email`. Spring Security 7.1.2
  adds PKCE by default only for public clients, so `SecurityConfig` sets `OAuth2AuthorizationRequestCustomizers.withPkce()`
  (`BrowserSignInIT` checks `S256` and a 43-character challenge). The ID token carries `sub`, `email`,
  `email_verified`, `preferred_username`, no roles.
- **Logout.** `OidcClientInitiatedLogoutSuccessHandler` with `{baseUrl}/` (must equal
  `QOPT_API_POST_LOGOUT_REDIRECT_URI`). Back-channel logout is not enabled; `backchannel.logout.url` stays unset.
- **Scripts (Bearer).** Resource server with the same issuer; only tokens with `azp = qopt-scripts` are accepted, a
  `qopt-api-admin` token gets 401.
- **Administration.** `keycloak-admin-client` with client `qopt-api-admin`: may list, create, update and disable
  users, not read clients (403) or realm settings. Users it creates (first administrator) get `emailVerified: true`
  and a temporary password.
- **Two addresses (B12).** No OpenID discovery (`IdentityProviderConfig`, `OidcProperties`): authorization and
  end-session endpoints use the browser address `QOPT_OIDC_ISSUER_URI`; token, JWK set and user-info calls go to
  `QOPT_KEYCLOAK_URL` (e.g. `http://keycloak:8080` in compose). Tokens must carry the browser issuer as `iss`. In
  production both may be the public address (empty `QOPT_KEYCLOAK_URL`).
- **Tests.** `qopt-api/src/test/.../testsupport/IdentityProvider` starts `keycloak/keycloak:26.8.2` with this realm and
  theme, `KC_HOSTNAME` on the unresolvable host `keycloak.invalid` and `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`; only the
  test browser maps that host, so every sign-in IT proves that the service never calls the browser address.

## 6. Check (`scripts/keycloak/check-realm.sh`)
Needs Docker with compose, `curl`, `jq`, `openssl`.

```bash
scripts/keycloak/check-realm.sh            # about 1 minute; exit 0 when all checks pass
KEEP=1 scripts/keycloak/check-realm.sh     # leave the containers running
```

The 82 checks cover:
- import and readiness (`/health/ready` on management port 9000, not published);
- client-credentials tokens of `qopt-scripts` and `qopt-api-admin` (issuer, `azp`, exact roles, Admin API audience,
  allowed and refused calls); wrong and literal-placeholder secrets refused; no client credentials for `qopt-api`;
- every setting of sections 2 and 3 read back; each secret equals its environment value; zero users after import;
- password policy on a throwaway user (length, user name, history, stored as `argon2`);
- authorization requests without PKCE or with an unknown redirect refused; login page title, theme, reset link, no
  registration link; full PKCE sign-in, wrong verifier refused, tokens without roles; Grafana role claim;
- brute force: four wrong passwords do not lock, the fifth does, then the correct password is refused.

**Result on 2026-11-25:** five consecutive runs on fresh stacks, all 82 checks passed; healthy 26-32 s after start;
about 650-700 MiB memory of the 1 GiB limit (ADR 0019 estimated 0.7 GB).

## 7. Login theme
`deploy/keycloak/themes/qopt/login/`: parent `keycloak.v2` (templates unchanged) plus `css/qopt.css` with the colours of
`qopt-web/src/shared/styles/tokens.css` (Light and Dark), the Geist font (OFL), the SPA's radii and focus ring, and the
product name instead of the Keycloak logo. Change `tokens.css` and `qopt.css` together. Screenshots:
`docs/backend/keycloak/login-{light,dark,phone}.png`.

Theme changes need a **new** container: Keycloak caches gzip copies in `data/tmp`, which survive a restart.

## 8. Open points
- **SMTP:** reset password is on, but no mail server is configured; add `smtpServer`, then consider verify e-mail.
- **Optimized start:** build a custom image with `kc.sh build` and run `start --optimized` (saves a few seconds).
- **Direct exposure:** `KC_PROXY_HEADERS=xforwarded` trusts `X-Forwarded-*`, so Keycloak must be reachable only
  through Traefik (port bound to 127.0.0.1).
- **Bootstrap administrator:** replace it with a permanent administrator and delete it.
- **Throwaway database:** the check uses PostgreSQL 17.12, the platform stack 18.0.
