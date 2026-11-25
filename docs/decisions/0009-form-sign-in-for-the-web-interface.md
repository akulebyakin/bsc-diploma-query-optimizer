# ADR 0009: Form sign-in for the web interface

- Status: superseded by ADR 0019 (Keycloak sign-in through a backend for frontend); was accepted (owner, 2026-11-23, pull request #86)
- Date: 2026-11-23
- Deciders: owner
- Amends ADR 0007 (authentication of the UI). Resolves open decision O4 of the UX specification (section 10).

## Context
ADR 0007 chose HTTP Basic with one administrator from environment variables for the UI and project registration in
the MVP. Since then:
- the platform has a user table with roles and deactivation (`docs/database`, issue #44; `UserAccountRepository`);
- the UX specification defines a sign-in screen SCR-01 with field messages V-01..V-03, ERR-01, ERR-02, a sign-out
  message I-01 and an expired-session message I-02 (sections 5.2 and 5.11), and an account menu with "Sign out";
- HTTP Basic shows the browser's own dialog: it cannot show these messages, cannot sign out (the browser keeps the
  credentials until it is closed) and cannot return the user to the page they opened after a session ends.

## Options
| Criterion | A. HTTP Basic (ADR 0007) | B. Form sign-in with a server session | C. External identity provider (OIDC) |
|---|---|---|---|
| SCR-01 messages and sign-out | No | Yes | Partly (the provider's page) |
| Uses the platform users and roles | Yes | Yes | Needs a mapping |
| New infrastructure | None | None (Spring Security form login) | A provider to run or rent |
| Scripts and experiments | Simple (`curl -u`) | Need a session and CSRF token | Need tokens |
| Fits ADR 0007 (monolith, no SPA) | Yes | Yes | Yes, with more configuration |

## Decision
Option B for the web interface, A kept for scripts:
- **Web pages:** Spring Security form login on `/login` (SCR-01) with the platform users; session cookie; CSRF
  protection on. Guests are redirected to SCR-01 and, after sign-in, back to the page they asked for. A wrong
  password and an unknown e-mail give the same message (ERR-01); "account deactivated" (ERR-02) is shown only after a
  correct password, so the page does not reveal which addresses exist. htmx requests of a guest get 401 with
  `HX-Redirect` instead of a redirect inside the page.
- **`/api/**` except ingest:** HTTP Basic for platform users with the role `ADMINISTRATOR`, unchanged, for the
  experiment scripts.
- **Ingest:** project bearer token, unchanged (ADR 0004, US7.1).

The administrator from `QOPT_ADMIN_USER` / `QOPT_ADMIN_PASSWORD` stays as the first account (`AdminUserConfig`).

## Consequences
- SCR-01, sign-out and the expired-session flow work as specified; pages can show who is signed in (masked name and
  roles in the account menu, NFR5).
- Three security filter chains instead of two (`SecurityConfig`); `EndpointSecurityTest` checks that every web page
  sends a guest to `/login` and every API endpoint answers 401.
- Pages that change data need the CSRF token; forms get it from Thymeleaf, htmx requests from the `csrf-*` meta
  tags (`app.js`).
- No "remember me", password reset or lockout after failed attempts in the MVP; SCR-01 tells users to ask the
  administrator. A lockout is a known limitation for a pilot outside a trusted network.
