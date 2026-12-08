#!/usr/bin/env bash
# Decides whether the commit HEAD_SHA has to be deployed (deploy.yml, job "changes"; docs/backend/deployment.md
# section 11.0). A deployment recreates every container: about 3 minutes without service, and every signed-in user is
# signed out, because the sessions are in a Redis without persistence (ADR 0022). A change of documentation alone
# does not change an image or the production compose file, so it is not worth that.
#
# Compares HEAD_SHA with DEPLOYED_SHA, the commit of the last deployment that succeeded, not with the previous
# commit: a change that was merged but not deployed (failed or skipped deployment) is then still seen.
# Prints "deploy=true" or "deploy=false" and, on standard error, the reason.
#   deploy=false  only when DEPLOYED_SHA is an ancestor of HEAD_SHA and every changed file is documentation:
#                 a file under docs/ (excluded from the image build by .dockerignore) or a Markdown file in the
#                 repository root (LOG.md, PLAN.md, ...).
#   deploy=true   in every other case, also when DEPLOYED_SHA is empty or unknown to this clone.
# Environment: HEAD_SHA (default HEAD), DEPLOYED_SHA.
set -euo pipefail

head="${HEAD_SHA:-HEAD}"
deployed="${DEPLOYED_SHA:-}"
documentation='^(docs/|[^/]+\.md$)'

decide() { echo "$2" >&2; echo "deploy=$1"; exit 0; }

[[ -n "$deployed" ]] || decide true "no earlier successful deployment known"
git cat-file -e "$deployed^{commit}" 2>/dev/null || decide true "deployed commit $deployed is not in this clone"
git merge-base --is-ancestor "$deployed" "$head" \
  || decide true "deployed commit $deployed is not an ancestor of $head"

files="$(git diff --name-only "$deployed" "$head")"
[[ -n "$files" ]] || decide false "no file changed since the deployed commit $deployed"
other="$(grep -Ev "$documentation" <<<"$files" || true)"
if [[ -n "$other" ]]; then
  decide true "changed since $deployed besides documentation: $(head -n 5 <<<"$other" | paste -sd' ' -)"
fi
decide false "only documentation changed since the deployed commit $deployed ($(wc -l <<<"$files" | tr -d ' ') files)"
