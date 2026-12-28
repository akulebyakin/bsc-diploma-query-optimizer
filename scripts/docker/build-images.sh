#!/usr/bin/env bash
# Builds the container images of the platform (ADR 0025, docs/backend/deployment.md), tagged
# <prefix>qopt-<module>:<git sha> (with "-dirty" when the working tree has uncommitted changes).
#
# Images are built for the modules of ADR 0025 that exist in this checkout: a Maven module listed in the root pom.xml
# for qopt-api, qopt-ingest, qopt-worker and qopt-migrate (docker/java-service.Dockerfile; qopt-migrate as the
# target "job", without a health check), and qopt-web when qopt-web/Dockerfile exists.
#
# Usage: scripts/docker/build-images.sh [module ...]      (no argument = every module found)
# Environment:
#   IMAGE_PREFIX       registry and namespace, e.g. ghcr.io/akulebyakin/ (default: none, local images)
#   DOCKER_BUILD_ARGS  extra arguments for every `docker build`, e.g. proxy settings or --secret for a proxy CA
#                      (split on spaces, so no argument may contain one)
#   BUILD_MAVEN_OPTS   MAVEN_OPTS of the Java build stage as one argument, so it may hold several properties, e.g.
#                      "-Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=3128" (default: none)
# Prints one line "<module> <image>" per built image at the end. Needs Docker with BuildKit.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

JAVA_MODULES=(qopt-api qopt-ingest qopt-worker qopt-migrate)
PREFIX="${IMAGE_PREFIX:-}"
read -r -a EXTRA <<<"${DOCKER_BUILD_ARGS:-}"
JAVA_EXTRA=()
if [[ -n "${BUILD_MAVEN_OPTS:-}" ]]; then JAVA_EXTRA=(--build-arg "MAVEN_OPTS=${BUILD_MAVEN_OPTS}"); fi

revision="$(git rev-parse HEAD)"
tag="$(git rev-parse --short=12 HEAD)"
if [[ -n "$(git status --porcelain)" ]]; then
  tag="${tag}-dirty"
fi

in_reactor() {
  grep -qE "^\s*<module>$1</module>" pom.xml && [[ -f "$1/pom.xml" ]]
}

found=()
for module in "${JAVA_MODULES[@]}"; do
  if in_reactor "$module"; then found+=("$module"); fi
done
if [[ -f qopt-web/Dockerfile ]]; then found+=(qopt-web); fi

if [[ $# -gt 0 ]]; then
  selected=()
  for wanted in "$@"; do
    if [[ " ${found[*]} " != *" ${wanted} "* ]]; then
      echo "no image for '${wanted}'; modules found: ${found[*]}" >&2
      exit 2
    fi
    selected+=("$wanted")
  done
else
  selected=("${found[@]}")
fi

built=()
for module in "${selected[@]}"; do
  image="${PREFIX}${module}:${tag}"
  echo ">>> building ${image}"
  if [[ "$module" == qopt-web ]]; then
    docker build ${EXTRA[@]+"${EXTRA[@]}"} --build-arg REVISION="$revision" -t "$image" qopt-web
  else
    target=service
    if [[ "$module" == qopt-migrate ]]; then target=job; fi
    docker build ${EXTRA[@]+"${EXTRA[@]}"} ${JAVA_EXTRA[@]+"${JAVA_EXTRA[@]}"} -f docker/java-service.Dockerfile --target "$target" \
      --build-arg MODULE="$module" --build-arg REVISION="$revision" -t "$image" .
  fi
  built+=("${module} ${image}")
done

printf '%s\n' "${built[@]}"
