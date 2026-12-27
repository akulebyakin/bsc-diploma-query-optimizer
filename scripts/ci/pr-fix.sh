#!/usr/bin/env bash
# Steps of .github/workflows/fix-pr.yml (ADR 0097). Always run from a checkout of main, never from the pull request.
#   gate              decides whether Claude Code corrects the failed pull request; writes pr, attempt, run_code
#   logs <dir>        saves the log of every failed job of the ci run RUN_ID
#   push <pr> <dir>   checks <dir>/fix.patch, commits it in the checkout <pr>, pushes it and comments
set -euo pipefail

MAX_ATTEMPTS=2
TRAILER='Claude-PR-Fix'
# the pipeline, the quality gates and the agent rules: a correction must not change what judges it
PROTECTED='^(\.github/|\.claude/|\.mvn/|config/|deploy/|scripts/ci/|mvnw|AGENTS\.md$|CLAUDE\.md$|\.gitleaks\.toml$)'
# added lines that switch a check off
SWITCHED_OFF='^\+.*(@Disabled|@Ignore\b|@SuppressWarnings|@SuppressFBWarnings|CHECKSTYLE[: ]*OFF|\b(it|test|describe)\.(skip|only|todo|fixme)\b|eslint-disable|@ts-(ignore|nocheck|expect-error))'
TEST_FILE='(/src/test/|\.(test|spec)\.tsx?$|/e2e/)'

run_url="${GITHUB_SERVER_URL:-https://github.com}/$GITHUB_REPOSITORY/actions/runs/${GITHUB_RUN_ID:-0}"

comment() { # <pr> <text>
  jq -n --arg b "$2

[Run]($run_url) of \`fix-pr\` (ADR 0097). To switch it off here, add the label \`no claude fix\`." '{body: $b}' \
    | gh api -X POST "repos/$GITHUB_REPOSITORY/issues/$1/comments" --input - >/dev/null
}

skip() {
  echo "::notice title=fix-pr::$1"
  exit 0
}

gate() {
  [[ "$HAS_SECRETS" == true ]] || skip "CLAUDE_CODE_OAUTH_TOKEN or AUTO_MERGE_TOKEN is not set; nothing was changed"
  local pr number labels last
  pr="$(gh api -X GET "repos/$GITHUB_REPOSITORY/pulls" -f state=open -f base=main \
    -f head="${GITHUB_REPOSITORY%%/*}:$HEAD_BRANCH" --jq '.[0] // empty')"
  [[ -n "$pr" ]] || skip "no open pull request to main for this branch"
  number="$(jq -r .number <<<"$pr")"
  labels="$(jq -r '.labels[].name' <<<"$pr")"
  [[ "$(jq -r .head.sha <<<"$pr")" == "$HEAD_SHA" ]] || skip "#$number has a newer commit"
  [[ "$(jq -r .draft <<<"$pr")" == false ]] || skip "#$number is a draft"
  ! grep -Eqx 'no claude fix|blocked' <<<"$labels" || skip "#$number has a label that switches this off"
  if [[ "$HEAD_BRANCH" == claude/project-thread-* ]] && ! grep -qx 'claude fix' <<<"$labels"; then
    skip "#$number belongs to a Claude session that watches ci itself"
  fi
  # corrections at the end of the branch, without a commit of anybody else between them
  last="$(gh api --paginate "repos/$GITHUB_REPOSITORY/pulls/$number/commits?per_page=100" \
    --jq ".[] | .commit.message | test(\"(^|\\n)$TRAILER: \")" \
    | awk '{ n = ($1 == "true") ? n + 1 : 0 } END { print n + 0 }')"
  if (( last >= MAX_ATTEMPTS )); then
    comment "$number" "CI is still red after $last corrections in a row, so Claude stops here. A new commit starts the count again."
    skip "#$number: $last corrections in a row, stopped"
  fi
  {
    echo "pr=$number"
    echo "attempt=$((last + 1))"
    # a dependency update brings code nobody has read: Claude reads and edits there, only ci runs it
    echo "run_code=$([[ "$(jq -r .user.type <<<"$pr")" == User ]] && echo true || echo false)"
  } | tee -a "$GITHUB_OUTPUT"
}

logs() {
  mkdir -p "$1"
  gh api "repos/$GITHUB_REPOSITORY/actions/runs/$RUN_ID/jobs?filter=latest&per_page=100" \
    --jq '.jobs[] | select(.conclusion == "failure" and .name != "ci-ok") | "\(.id) \(.name | gsub("[^A-Za-z0-9]+"; "-"))"' \
    | while read -r id name; do
        # curl, not gh: the gh of the hosted runner refuses a log with colour codes ("terminal escape sequences")
        curl -sSL --fail-with-body --retry 3 -H "Authorization: Bearer $GH_TOKEN" \
          "${GITHUB_API_URL:-https://api.github.com}/repos/$GITHUB_REPOSITORY/actions/jobs/$id/logs" | sed 's/\x1b\[[0-9;]*m//g' > "$1/$name.log"
        wc -l "$1/$name.log"
      done
}

push() {
  local result="$2" summary files bad
  if [[ ! -f "$result/fix.patch" ]]; then
    comment "$PR" "CI failed and Claude could not finish a correction. The reason is in the run."
    exit 1
  fi
  summary="$(jq -r '.summary // empty' "$result/result.json" 2>/dev/null | tr '\n' ' ' | tr -d '@' | cut -c1-600 || true)"
  if [[ ! -s "$result/fix.patch" ]]; then
    comment "$PR" "CI failed. Claude changed nothing: ${summary:-no reason given}"
    return
  fi
  result="$(cd "$result" && pwd)"
  cd "$1"
  git apply --index --binary "$result/fix.patch"
  files="$(git diff --cached --no-renames --name-only)"
  bad="$(grep -E "$PROTECTED" <<<"$files" || true)"
  bad+="$(git diff --cached --no-renames --name-only --diff-filter=D | grep -E "$TEST_FILE" || true)"
  bad+="$(git diff --cached --no-renames -U0 -- ':!*.md' | grep -E "$SWITCHED_OFF" || true)"
  if [[ -n "$bad" ]]; then
    printf 'Refused because of:\n%s\n' "$bad"
    comment "$PR" "CI failed. Claude's correction was not pushed: it changes the pipeline or a quality gate, deletes a test or switches a check off. ${summary}"
    exit 1
  fi
  git -c user.name='github-actions[bot]' -c user.email='41898282+github-actions[bot]@users.noreply.github.com' \
    -c core.hooksPath=/dev/null commit -q -m "Correct the failed checks of #$PR" -m "$summary" -m "$TRAILER: $ATTEMPT"
  # not forced: when somebody pushed in the meantime, their commit wins and this one is dropped
  if ! git push -q "https://x-access-token:$PUSH_TOKEN@github.com/$GITHUB_REPOSITORY.git" "HEAD:refs/heads/$HEAD_BRANCH"; then
    echo "::error title=fix-pr::the push was refused (a newer commit on the branch, or the rights of AUTO_MERGE_TOKEN)"
    exit 1
  fi
  comment "$PR" "Claude corrected the failed checks ($ATTEMPT of $MAX_ATTEMPTS): $summary

$(awk '{ print "- `" $0 "`" }' <<<"$files")"
}

case "${1:-}" in
  gate) gate ;;
  logs) logs "$2" ;;
  push) push "$2" "$3" ;;
  *) echo "usage: $0 gate | logs <dir> | push <pr checkout> <result dir>" >&2; exit 2 ;;
esac
