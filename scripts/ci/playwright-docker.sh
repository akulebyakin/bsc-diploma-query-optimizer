#!/usr/bin/env bash
# Runs the Playwright CLI of qopt-web in the official Playwright container (mcr.microsoft.com/playwright, the version
# pinned in qopt-web/node_modules), for hosts without Chromium's system libraries and without root, such as the
# self-hosted CI runner. The same image makes the visual reference images (qopt-web/scripts/visual-update.sh).
#
# Usage: scripts/ci/playwright-docker.sh test [ARGS...]   (run from qopt-web or a directory below the repository)
# The repository is mounted at its own path, the container shares the host network (so localhost reaches the host's
# servers and the Docker Compose stack) and runs as the calling user, so the files it writes stay the caller's.
# CI, VISUAL, PLAYWRIGHT_* and QOPT_* variables are passed through. Needs Docker and `npm ci` in qopt-web.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
VERSION="$(node -p "require('$ROOT/qopt-web/node_modules/@playwright/test/package.json').version")"
ENV_ARGS=()
while IFS='=' read -r name _; do
  ENV_ARGS+=(-e "$name")
done < <(env | grep -E '^(CI|VISUAL|PLAYWRIGHT_[A-Z_]+|QOPT_[A-Z0-9_]+)=' || true)

exec docker run --rm --ipc=host --network host --user "$(id -u):$(id -g)" -e HOME=/tmp "${ENV_ARGS[@]}" \
  -v "$ROOT":"$ROOT" -w "$PWD" "mcr.microsoft.com/playwright:v$VERSION-noble" npx playwright "$@"
