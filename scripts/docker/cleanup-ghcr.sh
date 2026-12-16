#!/usr/bin/env bash
# Lists, and with --apply deletes, old versions of the platform images in the GitHub Container Registry
# (docs/containerization/README.md, "Registry clean-up"). Dry run by default: nothing is deleted without --apply.
#
# deploy.yml pushes every green commit of main as ghcr.io/<owner>/qopt-<module>:<12-character SHA> and moves the tag
# "main" (no "latest"). rollback.yml needs the SHA tags of earlier commits, so this script keeps per package:
#   - the version tagged "main";
#   - the newest KEEP versions (by creation time) that carry a SHA tag (default 10), the rollback window;
#   - every version with any other tag (never touched);
#   - untagged versions, unless --include-untagged: a multi-platform index or a build attestation refers to untagged
#     manifests, and deleting one of those breaks the image that refers to it.
# A version is deleted only when all its tags are 12-character SHA tags and it is outside the rollback window.
#
# Usage: GITHUB_TOKEN=... scripts/docker/cleanup-ghcr.sh [--apply] [--include-untagged] [module ...]
#        (no module = qopt-api qopt-ingest qopt-worker qopt-migrate qopt-web)
# Environment:
#   GITHUB_TOKEN   token with read:packages (and delete:packages for --apply); never printed
#   GHCR_OWNER     owner of the packages (default akulebyakin)
#   OWNER_KIND     users (default) or orgs
#   KEEP           number of SHA-tagged versions to keep per package (default 10, at least 1)
#   GITHUB_API_URL API base URL (default https://api.github.com)
# Needs curl and jq. Run weekly by .github/workflows/cleanup-images.yml, or by hand.
set -euo pipefail

apply=0
untagged=0
modules=()
for arg in "$@"; do
  case "$arg" in
    --apply) apply=1 ;;
    --include-untagged) untagged=1 ;;
    -h|--help) sed -n '2,23p' "$0"; exit 0 ;;
    -*) echo "unknown option: $arg" >&2; exit 2 ;;
    *) modules+=("$arg") ;;
  esac
done
[[ ${#modules[@]} -gt 0 ]] || modules=(qopt-api qopt-ingest qopt-worker qopt-migrate qopt-web)

for tool in curl jq; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 2; }
done
: "${GITHUB_TOKEN:?set GITHUB_TOKEN (read:packages; delete:packages for --apply)}"
owner="${GHCR_OWNER:-akulebyakin}"
kind="${OWNER_KIND:-users}"
keep="${KEEP:-10}"
api="${GITHUB_API_URL:-https://api.github.com}"
[[ "$kind" == users || "$kind" == orgs ]] || { echo "OWNER_KIND must be users or orgs" >&2; exit 2; }
[[ "$keep" =~ ^[0-9]+$ && "$keep" -ge 1 ]] || { echo "KEEP must be a whole number of at least 1" >&2; exit 2; }

gh_api() {
  # the token goes to curl through a header file on stdin, not on the command line
  local method="$1" path="$2"
  printf 'header = "Authorization: Bearer %s"\n' "$GITHUB_TOKEN" |
    curl -sS -f -K - -X "$method" -H 'Accept: application/vnd.github+json' \
      -H 'X-GitHub-Api-Version: 2022-11-28' "${api}${path}"
}

if [[ $apply -eq 1 ]]; then mode="APPLY"; else mode="dry run (add --apply to delete)"; fi
echo "owner ${owner} (${kind}), keep main + ${keep} newest SHA tags, untagged: $([[ $untagged -eq 1 ]] && echo delete || echo keep); ${mode}"

total_delete=0
for module in "${modules[@]}"; do
  versions='[]'
  page=1
  while :; do
    chunk="$(gh_api GET "/${kind}/${owner}/packages/container/${module}/versions?per_page=100&page=${page}")"
    count="$(jq 'length' <<<"$chunk")"
    versions="$(jq -s 'add' <(echo "$versions") <(echo "$chunk"))"
    [[ "$count" -eq 100 ]] || break
    page=$((page + 1))
  done

  # one line per version: action, id, created_at, tags
  plan="$(jq -r --argjson keep "$keep" --argjson untagged "$untagged" '
    def sha_tag: test("^[0-9a-f]{12}$");
    sort_by(.created_at) | reverse
    | [ .[] | {id, created_at, tags: (.metadata.container.tags // [])} ]
    | ( [ .[] | select((.tags | length) > 0 and (.tags | all(sha_tag))) | .id ][:$keep] ) as $window
    | .[]
    | .id as $id
    | (if any(.tags[]; . == "main") then "keep-main"
       elif (.tags | length) == 0 then (if $untagged == 1 then "delete" else "keep-untagged" end)
       elif (.tags | all(sha_tag)) | not then "keep-other-tag"
       elif any($window[]; . == $id) then "keep-window"
       else "delete" end) as $action
    | [$action, (.id | tostring), .created_at, (.tags | join(","))] | @tsv' <<<"$versions")"

  echo
  echo "== ${module}: $(jq 'length' <<<"$versions") versions"
  if [[ -n "$plan" ]]; then
    printf '%s\n' "$plan" | awk -F'\t' '{ printf "  %-15s %-12s %-22s %s\n", $1, $2, $3, ($4 == "" ? "(untagged)" : $4) }'
  fi
  while IFS=$'\t' read -r action id _ _; do
    [[ "$action" == delete ]] || continue
    total_delete=$((total_delete + 1))
    if [[ $apply -eq 1 ]]; then
      gh_api DELETE "/${kind}/${owner}/packages/container/${module}/versions/${id}" >/dev/null
      echo "  deleted ${id}"
    fi
  done <<<"$plan"
done

echo
if [[ $apply -eq 1 ]]; then echo "deleted ${total_delete} version(s)"; else echo "would delete ${total_delete} version(s)"; fi
