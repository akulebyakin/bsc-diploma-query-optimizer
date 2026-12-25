# Keycloak realm `qopt` (step B7, realm part)

Realm for ADR 0019: sign-in in Keycloak through a backend for frontend, authorization in the platform database.

| File | Purpose |
|---|---|
| `deploy/keycloak/realm-qopt.json` | Realm export: clients, roles, password policy, brute-force detection. No human users, no secrets. |
| `deploy/keycloak/compose.keycloak.yml` | Keycloak in production mode with the realm import and a throwaway PostgreSQL, for the check. |
| `deploy/keycloak/themes/qopt/login/` | Login theme `qopt` with the SPA's look. |
| `scripts/keycloak/check-realm.sh` | Starts the compose file with generated secrets, runs 86 checks, tears down. |

## 1. Version and sources
| Item | Value |
|---|---|
| Image | `keycloak/keycloak:26.8.2` (2026-11-05), pinned by digest `sha256:7e66a96e…38b3`; Docker Hub mirror |
| Property names verified against | `kc.sh start --help`, `@keycloak/keycloak-admin-client` 26.8.2 representations, strings in the server jars, and `check-realm.sh` reading every setting back |
| Not verified against | the written 26.8 guides (site unreachable) |

## 2. Clients

| Client | Flows | Used by | Notes |
|---|---|---|---|
| `qopt-api` | authorization code + PKCE `S256` | `qopt-api` (BFF) | Redirect and post-logout URIs from the environment. No direct grants, implicit flow, service account or web origins. Front-channel logout off. |
| `qopt-scripts` | client credentials | experiment scripts (Bearer) | No realm-management roles; the platform maps its subject to a `user_account` (ADR 0019, 0037). |
| `qopt-api-admin` | client credentials | `qopt-api` → Admin API (SCR-13, first administrator) | Only `manage-users` and `view-users`; default scope `kc-admin-api`. |
| `grafana` | authorization code + PKCE `S256` | Grafana (ADR 0023) | Roles `grafana-admin`, `grafana-viewer` in the claim `grafana_roles`. |

All clients are confidential with `fullScopeAllowed: false`: `qopt-api` gets no role claims; authorization stays in
`user_role`.

| Finding | Detail |
|---|---|
| Admin API audience | in 26.8 a client-credentials token gets `401` from `/admin/realms/qopt/...` without it; built-in scope `kc-admin-api` adds it |
| Service-account roles | the only entry in `users` is `service-account-qopt-api-admin` (a realm import can assign roles only this way); `GET /users/count` = 0 |

## 3. Realm settings

| Setting | Value | Why |
|---|---|---|
| Password policy | `length(7) and regexPattern(.*[A-Za-z].*) and specialChars(1) and notUsername and passwordHistory(3) and hashAlgorithm(argon2)` | at least 7 characters, a Latin letter and a symbol (ADR 0072); Argon2 explicit |
| Brute-force detection | strategy `MULTIPLE`, 5 failures, wait 60 s doubling up to 15 min, window 12 h, no permanent lockout; 2 failures within 1 s lock 60 s | closes ADR 0009's "no lockout" without permanent lock-out |
| Registration | on, e-mail as user name | self sign-up, role `DEVELOPER` (ADR 0067); administrators still add users (SCR-13) |
| Reset password | on | needs SMTP (section 8) |
| Verify e-mail | off | no mail server in the demo; the Admin API creates users with `emailVerified: true` |
| `sslRequired` | `external` | TLS ends at Traefik |
| Login with e-mail | on; no duplicate e-mails; user name not editable | |
| Lifetimes | access token 5 min, SSO idle 30 min, SSO max 10 h | tokens stay on the server; short tokens limit a leak |
| Events | login and admin events, 30 days | evidence of failed sign-ins and admin changes |
| Display name, theme | "Query Optimizer", `qopt` | |

## 4. Secrets and configuration
**Choice:** Keycloak replaces `${VAR}` in the realm file on `--import-realm` (one file, no `kcadm` init process).

| Rule | Why |
|---|---|
| Every compose variable is `${VAR:?}` | compose refuses to start instead of importing a literal `${...}` |
| Import only if the realm is missing (`IGNORE_EXISTING`) | env changes later do **not** change the realm: rotate in the admin console or `kcadm.sh`; in the demo drop the `keycloak` database |
| A running realm keeps its old password policy | change it in the admin console: Realm settings / Authentication → Policies → Password policy |
| Never export the realm back | masked secrets, generated ids; edit `realm-qopt.json` by hand and run the check |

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
Code: `qopt-api/.../security/`; description: `qopt-api/README.md`.

| Use | How |
|---|---|
| Browser (BFF) | registration `keycloak`, client `qopt-api`, scope `openid,profile,email`; `SecurityConfig` adds PKCE (`withPkce()`, Spring adds it only for public clients; `BrowserSignInIT` checks `S256`). ID token: `sub`, `email`, `email_verified`, `preferred_username`, no roles |
| Logout | `OidcClientInitiatedLogoutSuccessHandler` with `{baseUrl}/` (= `QOPT_API_POST_LOGOUT_REDIRECT_URI`); no back-channel logout |
| Scripts (Bearer) | resource server, same issuer; only `azp = qopt-scripts` accepted (`qopt-api-admin` token → 401) |
| Administration | `keycloak-admin-client` with `qopt-api-admin`: list, create, update, disable users; clients and realm settings → 403. Created users get `emailVerified: true` and a temporary password |
| Two addresses (B12) | no discovery: authorization and end-session use the browser address `QOPT_OIDC_ISSUER_URI`; token, JWK set, user-info go to `QOPT_KEYCLOAK_URL` (e.g. `http://keycloak:8080`). `iss` = browser issuer. In production both may be public (empty `QOPT_KEYCLOAK_URL`) |
| Tests | `testsupport/IdentityProvider` starts 26.8.2 with this realm and theme, `KC_HOSTNAME=keycloak.invalid`, `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`; only the test browser resolves that host, so each sign-in IT proves the service never calls the browser address |

## 6. Check (`scripts/keycloak/check-realm.sh`)
Needs Docker with compose, `curl`, `jq`, `openssl`.

```bash
scripts/keycloak/check-realm.sh            # about 1 minute; exit 0 when all checks pass
KEEP=1 scripts/keycloak/check-realm.sh     # leave the containers running
```

| Area of the 86 checks | What |
|---|---|
| Start | import, `/health/ready` on management port 9000 |
| Client credentials | `qopt-scripts`, `qopt-api-admin` tokens: issuer, `azp`, roles, Admin API audience, allowed and refused calls; wrong or placeholder secrets refused; none for `qopt-api` |
| Settings | every setting of sections 2 and 3 read back; secrets equal their env values; zero users |
| Password policy | throwaway user: length, Latin letter, symbol, user name, history, stored as `argon2` |
| Browser flow | no PKCE or unknown redirect refused; theme, reset and registration links; full PKCE sign-in; wrong verifier refused; Grafana role claim |
| Brute force | 4 wrong passwords do not lock, the 5th does, then the right password is refused |

**Result 2026-12-24:** 86/86 passed. **2026-11-25:** 5 runs on fresh stacks, 82/82 passed; healthy after 26-32 s; 650-700 MiB of the 1 GiB limit.

## 7. Login theme
`deploy/keycloak/themes/qopt/login/`: parent `keycloak.v2` + `css/qopt.css` with the colours of
`qopt-web/src/shared/styles/tokens.css` (Light, Dark), Geist font, SPA radii and focus ring. Change both files
together. Screenshots: `docs/backend/keycloak/login-{light,dark,phone}.png`. Theme changes need a **new** container
(gzip copies in `data/tmp` survive a restart). Production shows them only once the
Coolify resource is no longer pinned to `b49f7d8` (`deployment.md` section 11.8).

## 8. Open points
| Item | Next step |
|---|---|
| SMTP | reset password is on but no mail server: add `smtpServer`, then consider verify e-mail |
| Optimized start | custom image with `kc.sh build`, `start --optimized` |
| Direct exposure | `KC_PROXY_HEADERS=xforwarded`: Keycloak must be reachable only through Traefik (127.0.0.1) |
| Bootstrap administrator | replace with a permanent administrator, delete it |
| Check database | the check uses PostgreSQL 17.12, the platform 18.0 |
