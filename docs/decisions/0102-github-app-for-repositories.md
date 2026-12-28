# ADR 0102: Repositories are connected through a GitHub App

- Status: accepted (owner, project thread 2026-12-28)
- Date: 2026-12-28
- Changes ADR 0092: access, runner, and how the workflow file gets into the repository

## Context
To connect a repository a person typed owner and name, created a fine-grained token, and copied a YAML file. The owner
wants to choose the repository in a list, get the file through a pull request, and use an own runner.

## Decision
| Part | Choice |
|---|---|
| Access | one GitHub App per platform, chosen repositories only |
| Creating the App | an administrator clicks "Connect GitHub"; the [manifest flow](https://docs.github.com/en/apps/sharing-github-apps/registering-a-github-app-from-a-manifest) sends the keys from GitHub straight to qopt, nobody types them |
| Keys | table `github_app` (V48), AES-256-GCM with a derived key of its own; readable by `svc_api` only |
| Webhook | none: qopt asks GitHub, as in ADR 0092, so a platform on localhost works |
| Who may connect what | the person signs in at GitHub; only repositories that the App has **and** the person may push to |
| Token of the person | in the server session only, up to 8 h |
| Token of the App | for one repository, 1 h, in memory only |
| Way back from GitHub | `state` of the session, used once; an `installation_id` in the address is ignored |
| Workflow | `addWorkflow` opens a pull request; a person merges it |
| Runner | GitHub's, or labels of an own runner; another runner is another pull request, the open one is closed |
| Who starts the action | the App is a bot, so the file names it in `allowed_bots`; a file without it counts as missing |
| Without an App | the token of ADR 0092 still works; it also needs Workflows |

```mermaid
sequenceDiagram
    actor U as User
    participant Q as qopt
    participant G as GitHub
    U->>Q: Connect GitHub
    opt first time, administrator
        Q->>G: manifest
        U->>G: Create GitHub App
        G->>Q: code, exchanged for the keys
    end
    U->>G: install, choose repositories, authorize
    G->>Q: code, exchanged for the person's token
    U->>Q: choose the repository and the runner
    Q->>G: pull request with qopt-fix.yml
    U->>G: add the secret, merge
```

## Alternatives
| Alternative | Why not |
|---|---|
| Fine-grained token only | typed by hand, one per repository |
| OAuth App | asks for all repositories of the person |
| App with webhooks | needs a public address |
| `allowed_bots: '*'` | in a public repository any App could start Claude Code |

## Consequences
- The App can change workflow files, so its key is worth more than a token of one repository: `svc_api` only, encrypted,
  never in a log or an answer.
- The App belongs to the GitHub account of the administrator who created it. If it is deleted there, an administrator
  opens `/projects/{id}/settings/repository?github=failed` and creates a new one.
- An own runner executes Claude Code and the build with the rights of its user: private repositories only.
- The web server allows `https://github.com` in the CSP `form-action`, for the manifest.
