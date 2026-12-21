# ADR 0055: Profile page and changing the own name

- Status: accepted (asked for by the owner on 2026-12-21)
- Date: 2026-12-21

## Context
A signed-in user could see only the masked name ("A. P.") and the roles in the account menu. There was no page that
shows the own account (full name, e-mail, roles, last sign-in), and only an administrator could set a name, when
adding the user. The owner asked for a profile page that shows the name, the e-mail and so on, and lets the user
change them.

Constraints: the platform keeps the account and its roles, Keycloak keeps the identity and the password (ADR 0019).
The e-mail is the Keycloak user name and the key that links a first sign-in to its account (`AccountSignIn`), so a
change of the e-mail touches sign-in, not only display. The role `svc_api` may already update `full_name`
(migration V14), so no migration is needed. The production demo account is shared by the expert reviewers.

## Options
| Criterion | A. Name only, e-mail read-only | B. Name and e-mail | C. Name, e-mail and password in the app |
|---|---|---|---|
| Risk to sign-in | none | e-mail change must update the Keycloak user name, re-verify the address, keep the link | as B, plus password handling in the API (ADR 0019 says the API never handles passwords) |
| Work | small: 2 operations, 1 page | needs e-mail verification flow (Keycloak sends mail; no SMTP configured) | largest |
| Demo account | a reviewer can only rename it | a reviewer could lock others out of it | as B |

## Decision
Option A. Two operations, open to every role (action `MANAGE_OWN_PROFILE`): `getProfile` (`GET /profile`) returns the
own account with name and e-mail in clear, and `updateProfile` (`PATCH /profile`) changes the own full name (1 to 200
characters, spaces tidied). The platform database is the source of the name the application shows; after the commit
the given and family name of the linked Keycloak user are set too (split as for `addUser`), best effort: when Keycloak
is not configured, the account is not linked yet, or the call fails, the platform keeps the new name and logs a
warning. The SPA adds "Profile" to the account menu (`/profile`), and after a change asks `GET /session` again so the
menu shows the new initials. The e-mail is shown as the sign-in name that an administrator changes.

## Consequences
- Every user can correct the own name without an administrator; others still see it masked.
- A Keycloak failure can leave Keycloak's own pages with the old name until the next change; the platform is not
  affected, because it never reads the name from the token.
- Changing the e-mail or the password stays outside the application (Keycloak administration). If it is needed later,
  it should go through Keycloak's own account flows rather than this API.
- The contract grows from 40 to 42 operations (`docs/api/CHANGELOG.md`, 0.10.0).
