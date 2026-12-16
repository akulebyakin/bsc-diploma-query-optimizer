# ADR 0048: Automatic squash merge and one required check of the pipeline

- Status: proposed (coding role, owner's task of 2026-12-07; accepted when the owner sets the token and the branch
  protection)
- Date: 2026-12-07
- Level: Implementation (delivery process). No requirement or KPI depends on it.

## Context
A pull request waits for a person to press "Merge" after its checks are green. A pull request runs only the checks
of the parts it touches (`ci.yml`, job `changes`), and branch protection of `main` names four jobs of `ci` one by
one. A skipped job counts as passed, so this works, but a job added later is not required until someone edits the
protection. The owner asked for the arrangement of his other repository: auto-merge with squash, and checks that
are split by path without blocking the merge.

One difference from that repository decides the token: here `deploy.yml` starts after `ci` on a push to `main`. A
merge made with the workflow token starts no workflow, so nothing would be deployed.

## Options
| Criterion | A. Auto-merge by the workflow token | B. Auto-merge by a token of the owner | C. Keep manual merges |
|---|---|---|---|
| `ci` and `deploy.yml` run after the merge | no | yes | yes |
| New secret | none | one personal access token, this repository only | none |
| Merge commit attributed to | `github-actions` | the owner | the owner |
| Waiting for a person | none | none | every pull request |

## Decision
Option B, with the structure of the other repository.
- **`ci-ok`** in `ci.yml`: runs always, needs every job, fails when one failed or was cancelled, passes when the
  rest succeeded or were skipped. Branch protection then requires `ci-ok` only (`attribution` was dropped with ADR 0039 on 2026-12-16).
- **`auto-merge.yml`**: on `opened`, `reopened` and `ready_for_review` it turns on auto-merge (squash) with the
  secret `AUTO_MERGE_TOKEN`. It skips drafts, forks, other authors (the repository is public), other base branches,
  the labels `no auto-merge` and `blocked`, and pull requests that change `.github/workflows/`. Without the secret
  it does nothing.
- The path split of `changes` and the label `full-ci` stay as they are.

## Consequences
- Every merge still starts a deployment (about 3 minutes without service); merges become more frequent.
- A pull request is merged on the fast checks of its parts. The full set runs on `main` after the merge, as
  before; a failure there stops the deployment, not the merge.
- The history of `main` gets one commit per pull request instead of a merge commit.
- The token can write to this repository. It is stored as an Actions secret and must be renewed when it expires.
- Until the owner sets the secret and changes the branch protection, nothing changes for a pull request except
  the extra job `ci-ok`.
