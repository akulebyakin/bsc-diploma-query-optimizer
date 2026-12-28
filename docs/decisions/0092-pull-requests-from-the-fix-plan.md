# ADR 0092: Pull requests from the fix plan

- Status: accepted (owner changed the requirement, project thread 2026-12-26)
- Date: 2026-12-26
- Access, runner and the way of the workflow file: changed by [ADR 0102](0102-github-app-for-repositories.md)
- Changes the scope of ADR 0003: US5.5 "automatic application of changes" becomes "a change is prepared as a pull
  request". Applying it without a person stays out of scope.

## Context
The owner wants accepted fixes to reach the code from the site. A correct change needs the whole project and its
tests; templates cover only an index or a setting. The platform has no source code and must never touch production.

## Decision
| Part | Choice |
|---|---|
| Who changes the code | Claude Code in GitHub Actions of the user's repository (`claude-code-action`, workflow `qopt-fix.yml`) |
| Start | `workflow_dispatch` with a new branch and the text of the plan |
| Pull request | opened by qopt with the connected token, so that the checks of the repository run |
| Merge | people only; qopt never writes to the base branch |
| Merged | the fixes count as "code changed", then the live check of ADR 0091 |
| State | asked from GitHub when somebody reads the plan, at most every 10 s: GitHub cannot call a platform on localhost |
| Access | fine-grained token for one repository, stored encrypted (AES-256-GCM, its own derived key), never returned; owner of the project or administrator |
| Runner | GitHub's, or the labels of an own runner that the user enters; only the shown file changes, nothing is stored |
| Claude key | a secret of the repository; qopt never sees it |
| Limit | one unfinished pull request per project |
| Tools of the agent | read, edit and the build tool; the push is a separate step, so the agent has no token to push |
| Storage | `repository_connection`, `fix_pull_request`, `fix_pull_request_item` (V42) |

```mermaid
sequenceDiagram
    actor U as User
    participant Q as qopt
    participant G as GitHub
    U->>Q: Create pull request
    Q->>G: start qopt-fix.yml (branch, text)
    G->>G: Claude Code changes the code, runs tests, pushes the branch
    Q->>G: open the pull request
    U->>G: review and merge
    Q->>G: state: merged
    Q->>Q: check live
```

## Alternatives
| Alternative | Why not |
|---|---|
| GitHub App with webhooks | needs a public address; the platform also runs locally |
| Claude Code on the qopt server | the server would run code of foreign repositories and hold the Claude key |
| Templates without an agent | only indexes and settings; no tests |

## Consequences
- Works for GitHub only, and needs working GitHub Actions and a Claude key there.
- One real run so far ([record](../testing/fix-plan-2026-12-26.md), part 3), without a merge; the page is marked "beta".
- On an own runner Claude Code runs the build with the rights of the runner's user; use it for private repositories only.
- The state does not move while nobody reads the plan.
- The text for the agent holds data of the application (statements without values), so a public repository shows it in
  its Actions log.
