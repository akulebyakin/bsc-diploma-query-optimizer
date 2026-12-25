# ADR 0073: A project is open to its members only

- Status: accepted (owner's choice "only own projects", project thread 2026-12-24)
- Date: 2026-12-24
- Amends: ADR 0019 (registering a project and its key were administrator actions), ADR 0067 (a new account read every
  project)

## Context
There was no project membership: every signed-in account saw every project. That was fine while an administrator
created the accounts. Since ADR 0067 anybody can sign up, so a stranger read, and as DEVELOPER worked in, other
people's projects.

## Options
| Criterion | A. Own projects only | B. Own projects, demo projects readable by all | C. Close the sign-up |
|---|---|---|---|
| A new account sees | an empty list | projects it never made | nothing, it cannot sign up |
| Accounts that exist already | restricted | restricted | still see everything |
| Change | table, every project request, members page | A plus a read-only mode | one setting |

## Decision
A. Table `project_member` (V33); the owner is `project.created_by_user_id`.

| Who | Sees the project | New key, members | Registers a project |
|---|---|---|---|
| Owner | yes | yes | yes |
| Member | yes | no (403) | yes |
| Administrator | every project | every project | yes |
| Client `qopt-scripts` | every project | own projects | with a role |
| Anybody else | no (404) | no (404) | yes |

- Membership opens the project; what a person may do in it still depends on their roles (UX specification 3.3).
- One place checks it: an interceptor in front of every API path with a project, problem, suggestion or verification
  id. A new path with an unknown id variable is refused until it is added there. Agent keys and assistant
  conversations check the same rule on each use.
- 404, not 403: an answer must not tell a stranger that the id exists.
- The demo account becomes a member of the demo projects in V33, so experts see what they saw.

## Consequences
- After the deployment, accounts that are neither owner, member nor administrator lose the projects until they are
  added.
- Each request on a project costs one more SQL statement.
- Sign-up e-mails are not verified (ADR 0067): who adds an e-mail trusts whoever signed up with it.
- Project names stay unique on the platform, so "name taken" tells that such a project exists.
- A removed member's open live stream ends with its connection, at most 15 minutes later.
- Accepting a suggestion still needs Tech lead and a database copy DBA; the owner of a project does not get these
  roles.
- The number of projects per account is not limited.
