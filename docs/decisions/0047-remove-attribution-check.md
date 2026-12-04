# ADR 0047: Remove the attribution check from CI (supersedes ADR 0039)

- Status: accepted (owner's request of 2026-12-04; the owner reviews it with the pull request)
- Date: 2026-12-04
- Supersedes: [ADR 0039](0039-attribution-check-on-pull-requests.md)
- Level: Implementation (repository process); not part of the research claim.

## Context
ADR 0039 added `.github/workflows/attribution.yml` and `scripts/ci/check_attribution.py`, which set the commit status
`attribution` on every pull request; branch protection of `main` required that status. On 2026-12-04 the owner asked
to remove the check from CI completely.

## Options
| Criterion | A: keep the check | B: keep it, not required | C: remove workflow, script and required status |
|---|---|---|---|
| Blocks a merge | yes | no | no |
| CI code to maintain | workflow, script, 13 tests | same | none |
| Enforcement of the AGENTS.md rule | automatic | advisory | by review only |

## Decision
Option C, as the owner asked. The workflow, the script and its tests are deleted, and the documentation no longer
describes the check. The rule in AGENTS.md ("Commits and branches": no attribution to AI tools, commits authored by
the owner) stays in force; it is now checked in review, and `.claude/settings.json` still sets the owner's git
identity and switches off tool trailers and pull request footers.

## Consequences
- Nothing in CI catches a commit, description or comment with such attribution; a reviewer has to.
- The required status `attribution` must be removed from the branch protection of `main` (Settings → Branches, or
  API `branches/main/protection/required_status_checks`). Until then no pull request can be merged, because no
  workflow sets that status any more.
- Pull requests opened before keep their old `attribution` status; it has no effect once the status is not required.
