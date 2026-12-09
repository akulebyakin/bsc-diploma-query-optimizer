#!/usr/bin/env bash
# Frees disk space on a self-hosted CI runner when the root file system is fuller than a threshold.
#
# Why: the runners keep Docker images and volumes between jobs. On 2026-12-08 the disk of qopt-ci-1 reached 94 %
# (147 unused images, 87 volumes left behind by test databases); the Elasticsearch inside SonarQube then refused to
# allocate its shards and three main runs in a row failed in job `java` (docs/cicd/README.md, gaps).
#
# What: only Docker objects no container uses. Volumes not attached to any container (left by Testcontainers and the
# compose stack of job `system`), and images no container uses whose creation date is older than PRUNE_IMAGE_AGE.
# The age filter compares the image's build date, so pulled images built long ago (postgres, sonarqube) are removed
# too and pulled again by the next job that needs them; that costs a few minutes once, only when the threshold is hit.
# Running containers, their images and their volumes are never touched, so a job of another runner on the same host
# keeps working.
#
# Environment:
#   PRUNE_THRESHOLD_PCT  prune only when the root file system is at least this full (default 70)
#   PRUNE_IMAGE_AGE      minimum age of an unused image to remove, a Docker duration (default 24h)
set -euo pipefail

threshold="${PRUNE_THRESHOLD_PCT:-70}"
image_age="${PRUNE_IMAGE_AGE:-24h}"

used_pct() { df --output=pcent / | tail -1 | tr -dc '0-9'; }

before="$(used_pct)"
if (( before < threshold )); then
  echo "[prune] disk ${before} % used, below ${threshold} %: nothing to do"
  exit 0
fi

echo "[prune] disk ${before} % used, at least ${threshold} %: removing unused Docker volumes and images"
docker volume prune -af | tail -1
docker image prune -af --filter "until=${image_age}" | tail -1
after="$(used_pct)"
echo "[prune] disk ${after} % used after pruning"
if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
  echo "Runner disk pruned on ${RUNNER_NAME:-unknown runner}: ${before} % -> ${after} % used" >> "$GITHUB_STEP_SUMMARY"
fi
if (( after >= 90 )); then
  # SonarQube's Elasticsearch stops allocating shards at 90 %; say so instead of failing later with a vaguer message
  echo "::warning title=Runner disk still full::${RUNNER_NAME:-runner} is at ${after} % after pruning; SonarQube will not start above 90 %"
fi
