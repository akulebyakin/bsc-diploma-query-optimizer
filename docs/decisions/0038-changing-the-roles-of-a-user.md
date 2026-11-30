# ADR 0038: Changing the roles of an existing user

- Status: accepted (coding role, item 3 of PLAN.md "Next engineering phase", 2026-11-30; the owner reviews it with
  the pull request)
- Date: 2026-11-30
- Amends: ADR 0021 (`PATCH /users/{userId}` stays deactivation only)

## Context
US7.2 asks for roles that decide who may do what, and SCR-13 is the page where an administrator manages users. The
API could add a user with roles (`addUser`) and deactivate one (`deactivateUser`, `PATCH /users/{userId}` with
`{"active": false}`), but not change the roles of an existing user. The owner's recheck of 2026-11-30 found it: an
administrator who gave a person the wrong role had to deactivate the account and add a new one with another e-mail.
The tutorial (`docs/api/guides/tutorial-verify-a-suggestion.md`) even asks the reader to give the scripts account
roles on the Administration page, which was not possible.

Facts that constrain the design:
- Roles are stored only in the platform database (`user_role`); `qopt_api` already has `INSERT` and `DELETE` on it
  (V14), and the audit trigger of V10 records every change. No schema change is needed.
- A browser session keeps the authorities it got at sign-in (`PlatformOidcUserService`); a bearer token gets them on
  every request (`PlatformJwtConverter`). A role change therefore reaches a browser session only through a new
  sign-in.

## Options
| Criterion | A. Widen `PATCH /users/{userId}` to `{active?, roles?}` | B. New `PUT /users/{userId}/roles` with `{roles}` |
|---|---|---|
| Existing clients of `deactivateUser` | Operation id and body schema change | Unchanged |
| Semantics | One operation for two unrelated changes, both optional | One idempotent replacement of the role set |
| Contract change | Breaking for generated clients (operation id) | Additive (minor version) |
| Role checks | One action for both | The same action (`MANAGE_USERS`) |

Rules for a change:

| Question | Decision | Why |
|---|---|---|
| Own account | Refused with 409 `OWN_ACCOUNT` when the new set lacks ADMINISTRATOR | An administrator could lock everyone out; the same reason as I-09 for deactivation. Adding or removing other roles of the own account is allowed |
| Empty set | 422 (V-14) | The same rule as `addUser` |
| Deactivated account | Allowed | Roles of an inactive account have no effect until it is reactivated (not supported today); refusing would add a rule without a benefit |
| Existing sessions | Ended after commit when the set changed | Otherwise a person keeps removed rights until the session times out |
| Same set again | 200, nothing written, sessions kept | Idempotent |

## Decision
Option B, `setUserRoles`: `PUT /users/{userId}/roles` with `{"roles": [...]}`, for ADMINISTRATOR only, returning the
user as `listUsers` shows it. The rules are those of the second table. Contract 0.6.0. The web interface gets a
"Change roles" action on SCR-13 with the same role checkboxes as "Add user".

## Consequences
- An administrator corrects roles without new accounts; the tutorial step works.
- A person whose roles change is signed out of the browser and signs in again with the new roles. The page says so
  in the confirmation.
- If Redis fails after the change, the sessions keep the old roles until they time out; this is logged as an error,
  as for deactivation.
- Tests: `UsersApiIT` (change, own account, empty set, unknown id, same set, sessions), the role matrix and the
  contract tests; SPA component tests of the dialog.
