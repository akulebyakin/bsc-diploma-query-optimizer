# ADR 0067: Self sign-up with the Developer role

- Status: accepted (owner, project thread 2026-12-21: "пусть заходит", "пусть сразу девелопер будет")
- Date: 2026-12-21
- Amends: ADR 0019 (accounts were created only by an administrator, SCR-13)

## Context
New people could not get in without an administrator. The owner wants anyone to sign up and start working.

## Options
| Criterion | A. Admin only (before) | B. Sign up, no role until an admin grants one | C. Sign up as DEVELOPER |
|---|---|---|---|
| Admin step before first use | yes | yes | no |
| New screen in the SPA | no | "waiting for access" | no |
| What a stranger can do | nothing | nothing | read problems, start verifications |

## Decision
C. Keycloak registration on (`registrationAllowed`, e-mail as user name). On the first browser sign-in of a
Keycloak user without platform account, `AccountSignIn.signInOrSignUp` creates the account with
`qopt.security.sign-up-role` (`QOPT_SIGN_UP_ROLE`, default `DEVELOPER`; empty = off), linked by subject.

```mermaid
flowchart LR
    R[Register in Keycloak] --> S[First sign-in]
    S --> Q{account for subject<br/>or verified e-mail?}
    Q -- yes --> OK[signed in]
    Q -- no --> E{e-mail used by<br/>another account?}
    E -- yes --> X[refused UNAUTHENTICATED]
    E -- no --> N[new account, DEVELOPER] --> OK
```

| Rule | Why |
|---|---|
| E-mail need not be verified (no SMTP) | it is never used to take over an account: an existing e-mail is refused |
| Only the browser flow creates accounts | script and agent tokens keep their configured accounts |
| Deactivated accounts stay refused | an administrator's decision wins |

## Consequences
- Administrators see new users in Settings → Users (`listUsers` lists every account) and change roles or deactivate.
- The prod realm is imported only once (`IGNORE_EXISTING`): registration is switched on there in the admin console.
- Anyone on the internet can read the demo data as DEVELOPER; accepted by the owner. Set `QOPT_SIGN_UP_ROLE=` to stop.
