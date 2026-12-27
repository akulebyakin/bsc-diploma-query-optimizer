# ADR 0097: Claude Code corrects failed pull requests and reviews those of other developers

- Status: accepted (owner, project thread 2026-12-27)
- Date: 2026-12-27

## Context
The owner wants a pull request with a red `ci` to be corrected without asking for it, for every author, and a review for
other developers only. The repository is public, its own runners have Docker access, and a green pull request of the
owner is merged without a person (ADR 0048).

## Decision
| Part | `fix-pr.yml` | `review-pr.yml` |
|---|---|---|
| Starts | `ci` of a pull request ended with a failure | pull request opened, reopened, ready for review |
| For | every author, Dependabot too | everybody except the owner and bots |
| Result | a commit on the same branch and a comment | comments on the lines, no approval |
| Skips | forks, drafts, labels `no claude fix`, `blocked`; `claude/project-thread-*` | forks, drafts, label `no claude review` |

```mermaid
flowchart LR
    ci["ci failed"] --> gate{"gate: skip, or two corrections already?"}
    gate -->|no| fix["fix: Claude Code, read-only token"]
    fix -->|patch| check{"push: patch allowed?"}
    check -->|yes| commit["commit on the branch"] --> again["ci starts again"]
    check -->|no| note["comment only"]
    gate -->|yes| stop["stop"]
```

| Risk | Answer |
|---|---|
| Endless loop | two corrections in a row, counted by the commit trailer `Claude-PR-Fix`; another commit starts again |
| Checks made green by weakening them | a patch is refused when it touches the pipeline, `config/`, `deploy/` or agent rules, deletes a test or adds a line that switches a check off |
| Code of the branch reads a token that can write | Claude and the push are separate jobs; the first has a read-only token |
| A dependency update with hostile code | Claude runs no commands there, only `ci` does |
| Two Claude sessions on one branch | branches of project threads are skipped, their session watches `ci` itself |

## Options
| Question | Chosen | Not chosen |
|---|---|---|
| Runner | GitHub's: a new machine per run, free for a public repository | `hetzner-ci`: access to Docker beside the builds of the production images, and it would take a place from `ci` |
| Where the correction goes | the same branch | a second pull request: one more to read and merge |
| Token of the push | `AUTO_MERGE_TOKEN` | the workflow token: its push starts no `ci` |

## Consequences
- A correction of the owner's pull request is merged by auto-merge once `ci` is green, like any other commit. Label
  `no auto-merge` when opening keeps it for a person.
- Every run uses the owner's Claude subscription.
- The line check knows common ways to switch a check off, not all; a loosened assertion passes it.
- A conflict with `main` starts no `ci`, so it is not corrected. Nightly runs are not covered.

## First run
2026-12-27, [PR 437](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/437) with a bug made on purpose:
[`fix-pr`](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/52158274061) pushed the right
correction 1.5 minutes after `ci` failed, and `ci` became green. Claude could not run the test itself: the sandbox was
missing. With the sandbox added, [PR 439](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/439) got the
right correction, again untested. In the sandbox the web tests do not start while the root has no `package.json`, so
`fix-pr` now writes one; on a runner the web and Java tests then pass. `review-pr` has no run yet.
