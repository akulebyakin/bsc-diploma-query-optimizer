# ADR 0049: No deployment for a change of documentation alone

- Status: proposed (coding role; the owner reviews it with the pull request)
- Date: 2026-12-08
- Amends ADR 0025 (continuous deployment with Coolify).

## Context
`deploy.yml` deploys after every successful `ci` run of a push to `main`. A deployment through Coolify recreates
every container: about 3 minutes without service, and every signed-in user is signed out, because the sessions are
in a Redis without persistence that is recreated too (ADR 0022). On 2026-12-07 and 2026-12-08 most merges changed
documentation only (for example pull request 280), and each of them did this to the platform while the experts of
the criteria were reviewing it.

## Options
| Criterion | A. Skip the deployment when only documentation changed | B. `paths-ignore` on the trigger | C. Redis with persistence and a volume | D. Merge rarely |
|---|---|---|---|---|
| Removes the outage of such a merge | yes | not possible: the trigger is `workflow_run` of `ci`, which has no path filter, and `ci` must run for documentation | no, only the sign-out | fewer, by discipline |
| Change of production | none | - | compose file; the Coolify resource is pinned to an old commit (`docs/backend/deployment.md` 11.8) | none |
| Risk | a change that needs a deployment is taken for documentation | - | first deployment of a changed compose file during the review | none |

## Decision
Option A, and D as a habit during the review. Option C stays open for after the defense.
- A job `changes` in `deploy.yml` runs `scripts/deploy/deployment-needed.sh`. It compares the commit with the commit of
  **the last deployment that succeeded** (newest successful run of `deploy.yml` whose job `deploy` succeeded), not
  with the previous commit, so a change whose deployment failed or was skipped is deployed with the next push.
- Documentation is: a file under `docs/` (not in the build context of any image, `.dockerignore`) or a Markdown file
  in the repository root. Everything else deploys, also `deploy/`, `scripts/` and `.github/`.
- It fails open: no earlier deployment found, an API error, or a deployed commit that is not an ancestor (after a
  rollback of history) all lead to a deployment.

## Consequences
- A merge of documentation alone no longer restarts the platform; `images` and `deploy` are shown as skipped and the
  run is green. The tag `main` of the images then stays at the last deployed commit.
- `ci` still runs for every push; nothing about the gates changes.
- After a rollback with `rollback.yml` a documentation merge does not redeploy the newer commit; the next change of
  code does.
- A file under `docs/` that an image or the production stack starts to read would be skipped wrongly. Today none
  does: `deploy/db-init/sql/01_roles.sql` is a copy, checked by `scripts/checks/check-deploy-copies.sh`. Such a file
  must be added to the script first.
- **Defect of the first version, found in its first run (2026-12-08, run 48032087054).** The run was for the commit
  of pull request 281, which is older than the script; the checkout of that commit had no
  `scripts/deploy/deployment-needed.sh`, the step did not fail (output piped to `tee`, shell without `pipefail`), the
  job output stayed empty, and `images` ran only for `deploy == 'true'`. The deployment was skipped although code had
  changed: the opposite of failing open. Fixed: the step accepts only the literal answer `deploy=false` as a reason
  to skip, and `images` runs unless the output is `false`.
- Not tested in the pipeline before the merge: a `workflow_run` workflow is read from `main` only. The script was run
  locally on the commits of pull requests 280 and 281 and on five edge cases; the lookup of the last deployment was
  run locally against the API.
