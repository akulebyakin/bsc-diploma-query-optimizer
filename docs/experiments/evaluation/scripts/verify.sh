#!/usr/bin/env bash
# verify.sh <results dir of exp1.sh>: Experiments 2 and 3 (PROTOCOL.md) for every suggestion of one Experiment 1 run.
#   exp2: 20 measured runs per variant, 40 more after INCONCLUSIVE (as the result page suggests)
#   exp3: one independent verification with 20 runs (new container, new run order)
# Saves one JSON per verification under <dir>/verifications/ and a summary verifications.tsv.
set -euo pipefail
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
dir=${1:?results dir}
snapshot=$(jq -r .id "$dir/snapshot.json")
mkdir -p "$dir/verifications"

verify_once() { # verify_once <suggestion> <runs> <label>; prints the verdict or the final status
  local options workload v status=none
  options=$(call GET "/suggestions/$1/verification-options") || { echo OPTIONS_FAILED; return; }
  workload=$(jq -r '[.workloads[] | select(.requests > 0)][0].id // empty' <<< "$options")
  [[ -n $workload ]] || { echo NO_WORKLOAD; return; }
  v=$(call POST "/suggestions/$1/verifications" \
      "{\"snapshotId\":$snapshot,\"workloadId\":\"$workload\",\"repetitions\":$2}" | jq -r .id) || { echo START_REFUSED; return; }
  log "verification $v of suggestion $1 ($3, $2 runs, workload $workload)"
  for _ in $(seq 1200); do
    status=$(call GET "/verifications/$v" | jq -r .status)
    [[ $status =~ ^(DONE|FAILED|REFUSED|CANCELLED)$ ]] && break
    sleep 3
  done
  call GET "/verifications/$v" | jq '{id, status, verdict, repetitions, requestedAt, startedAt, finishedAt, failureReason}' \
    > "$dir/verifications/$1-$3-run.json"
  if [[ $status != DONE ]]; then echo "$status"; return; fi
  call GET "/verifications/$v/result" | jq --arg w "$workload" '{verdict, ratio, ciLower, ciUpper, baselineCv, cvLimit,
    before, after, conditions, workload: $w, measuredRuns: (.measurements | length)}' > "$dir/verifications/$1-$3.json"
  jq -r .verdict "$dir/verifications/$1-$3.json"
}

printf 'suggestion\tkind\texp2_attempt1\texp2_attempt2\texp3_independent\n' > "$dir/verifications.tsv"
tail -n +2 "$dir/suggestions.tsv" | while IFS=$'\t' read -r id kind _; do
  a1=$(verify_once "$id" 20 exp2-a1); a2=-
  [[ $a1 == INCONCLUSIVE ]] && a2=$(verify_once "$id" 40 exp2-a2)
  a3=$(verify_once "$id" 20 exp3)
  printf '%s\t%s\t%s\t%s\t%s\n' "$id" "$kind" "$a1" "$a2" "$a3" | tee -a "$dir/verifications.tsv" >&2
done
