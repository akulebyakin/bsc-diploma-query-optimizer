# ADR 0039: Attribution check on pull requests

- Status: withdrawn on 2026-12-16 at the owner's request. The rule against AI attribution is dropped, and the
  workflow, script and tests are removed. The text below is kept as history.
- Date: 2026-11-30
- Enforces: AGENTS.md, "Commits and branches" (no attribution to AI tools in commits, pull requests, code,
  comments, documentation, logs)

## Context
AGENTS.md forbids attribution to AI tools anywhere in the repository and its pull requests, with one exception: the
AI-use statement of the thesis and the BA document must name the tools (university rule,
`docs/university/requirements-and-deadlines.md`). The rule was only written down. `main` already holds ten commits
whose author and committer is an AI tool, and on 2026-11-30 a merge commit with such an author appeared on the branch
of an open pull request. The owner asked for a check that blocks the merge when a pull request description,
a commit author, a commit message, a comment or the changed code carries such attribution.

## Options
| Criterion | A: job in `ci.yml` | B: own workflow, commit status, branch protection | C: review by hand |
|---|---|---|---|
| Sees a comment added after the last push | no (runs on pushes) | yes (comment and review events) | if noticed |
| Blocks the merge | only if required | yes, required status `attribution` | no |
| Depends on the path filters and run time of CI | yes | no (seconds, own concurrency group) | no |

## Decision
Option B. `scripts/ci/check_attribution.py` (standard library only, unit tests in
`scripts/ci/test_check_attribution.py`) reads the pull request through the GitHub API and checks:
1. title and description;
2. author and committer of every commit of the pull request (name, e-mail, login) and every commit message,
   trailers included;
3. conversation comments, review summaries and review comments;
4. the added lines, except in `docs/thesis/`, `docs/university/`, `AGENTS.md` and the files of the check itself.

Text is checked for attribution markers (a "generated/written/created with <tool>" phrase, a Co-authored-by trailer or
an Assisted-by/Generated-by trailer naming a tool, a link to a tool's site, a tool's e-mail address), not for a bare
tool name, so that a comment can still discuss a tool. Identities are checked for a tool name. The workflow
`.github/workflows/attribution.yml` runs on pull request, comment and review events and on demand, and sets the commit
status `attribution` on the head commit. Branch protection of `main` requires that status, admins included.

## Consequences
- A pull request with such attribution cannot be merged until the text is edited or the commits are rewritten on the
  branch. The old commits on `main` stay (history is not rewritten); only the commits of a pull request are checked.
- The list of tools and markers is a heuristic: a tool missing from the list or an unusual phrase passes, and a phrase
  such as "created with Cursor" in a code comment about a text cursor would fail. The tests pin the cases that must
  pass and fail; the list is extended there.
- Comment events use the workflow of `main`, so they take effect after this change is merged. Pull requests opened
  before have no status until their next event or a manual run with their number.
- Branch protection blocks direct pushes to `main`; every change goes through a pull request, as AGENTS.md asks when
  more than one agent is active.
