# ADR 0037: The scripts client's account may be linked to a person

- Status: accepted (coding role, found while running task T4 of PLAN.md, 2026-11-30; the owner reviews it with the
  pull request)
- Date: 2026-11-30
- Amends: ADR 0019 (how a token of `qopt-scripts` finds its platform account)

## Context
A client-credentials token of the Keycloak client `qopt-scripts` acts as the platform account whose e-mail is in
`QOPT_SCRIPTS_ACCOUNT_EMAIL` (ADR 0019, `docs/api/guides/authentication.md`). `AccountSignIn` looked that account up
like a browser sign-in by e-mail: only when the account was not linked to another identity-provider subject yet.

The documented setup (`docs/api/guides/getting-started.md`, section 1) is: an administrator adds a user on the
Administration page or with `POST /users`, puts its e-mail into `QOPT_SCRIPTS_ACCOUNT_EMAIL` and restarts `qopt-api`.
But `addUser` creates the Keycloak user and stores its subject in the account at once (`UserAdministration.addUser`).
So every account an administrator can create is already linked, and the scripts token was refused with 401
(`Sign-in refused: account N is linked to another subject`). The bootstrap administrator's account is linked as well.
The only working setup was an account written by SQL, which is what `BearerTokenIT` uses; the documented path was
never tested. Running the loop-closing experiment (T4) end to end found it.

## Options
| Criterion | A. Keep; document an SQL step | B. Use the configured account whatever its link | C. `addUser` does not link; link on first sign-in by verified e-mail |
|---|---|---|---|
| Documented setup works | No (needs database access) | Yes | Yes, until the person signs in once |
| Who decides which account the token acts as | Operator | Operator (`QOPT_SCRIPTS_ACCOUNT_EMAIL`), as documented | Operator, but the account becomes unusable for scripts after a sign-in |
| Takeover of an account by e-mail | Not possible | Not possible: only the one configured e-mail, only for tokens issued to `qopt-scripts` | Possible window between creation and first sign-in |
| Change | Documentation | Three lines in `AccountSignIn` | `addUser`, sign-in flow, tests |

## Decision
Option B. For a token issued to `qopt-scripts` (`azp` checked first by `PlatformJwtConverter`), the third step of
`AccountSignIn` takes the account of `QOPT_SCRIPTS_ACCOUNT_EMAIL` whether or not a person's subject is linked to it.
A link that exists is kept; an unlinked account is still linked to the service account on first use, as before. The
first two steps (subject, verified e-mail of an unlinked account) are unchanged, so no browser sign-in can take over
an account.

## Consequences
- The setup of `getting-started.md` works as written; the person whose account is configured can still sign in to it
  in the browser, and the script acts with the same roles. Operators who want a separate identity for scripts create a
  separate account for it (`authentication.md`, security notes: least privilege).
- Anyone with the client secret of `qopt-scripts` acts as the configured account, which is what the documentation
  already said.
- Tests: `AccountSignInTest.theScriptClientUsesItsConfiguredAccountEvenWhenAPersonIsLinkedToItAndKeepsThatLink`,
  `BearerTokenIT.aScriptTokenActsAsItsAccountAlsoWhenAPersonIsLinkedToIt` (Keycloak).
