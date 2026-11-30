#!/usr/bin/env bash
# Vulnerability scan of every platform image (ADR 0024, step B15, docs/testing/README.md "Quality gates").
#
# Builds the images with scripts/docker/build-images.sh (or takes the images given as arguments) and scans each with
# Trivy: vulnerabilities only, severity HIGH and CRITICAL, only findings that have a fixed version (--ignore-unfixed).
# Accepted findings, each with a reason and an expiry date: .trivyignore.yaml.
# Every image is scanned even when an earlier one fails; the exit code is 1 when any image has such a finding.
#
# Usage: scripts/ci/scan-images.sh                 build every image found by build-images.sh, then scan
#        scripts/ci/scan-images.sh IMAGE [IMAGE...] scan these images only (no build)
# Environment:
#   TRIVY_IMAGE        Trivy image (default: the tag used in .github/workflows/ci.yml)
#   TRIVY_CACHE_DIR    vulnerability database cache, mounted into the container (default ~/.cache/trivy)
#   TRIVY_DOCKER_ARGS  extra `docker run` arguments, e.g. proxy settings (split on spaces)
#   DOCKER_BUILD_ARGS  passed on to build-images.sh
#   SCAN_REPORT_DIR    where the tables are written (default target/image-scan)
# Needs Docker.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

TRIVY_IMAGE="${TRIVY_IMAGE:-aquasec/trivy:0.76.1}"
CACHE_DIR="${TRIVY_CACHE_DIR:-$HOME/.cache/trivy}"
REPORT_DIR="${SCAN_REPORT_DIR:-$ROOT/target/image-scan}"
read -r -a EXTRA <<<"${TRIVY_DOCKER_ARGS:-}"

images=()
if [[ $# -gt 0 ]]; then
  images=("$@")
else
  # build-images.sh ends with one line "<module> <image>" per built image
  build_log="$(mktemp)"
  scripts/docker/build-images.sh | tee "$build_log"
  while read -r _ image; do
    images+=("$image")
  done < <(grep -E '^qopt-[a-z]+ [^ ]+:[^ ]+$' "$build_log")
  rm -f "$build_log"
fi
[[ ${#images[@]} -gt 0 ]] || { echo "no image to scan" >&2; exit 2; }

mkdir -p "$CACHE_DIR" "$REPORT_DIR"
trivy() {
  docker run --rm "${EXTRA[@]}" -v /var/run/docker.sock:/var/run/docker.sock -v "$CACHE_DIR:/root/.cache/trivy" \
    -v "$ROOT/.trivyignore.yaml:/trivyignore.yaml:ro" "$TRIVY_IMAGE" "$@"
}

trivy image --download-db-only --no-progress

failed=()
for image in "${images[@]}"; do
  name="$(basename "${image%%:*}")"
  echo ">>> trivy ${image}"
  if trivy image --skip-db-update --no-progress --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed \
       --ignorefile /trivyignore.yaml --exit-code 1 --format table "$image" | tee "$REPORT_DIR/${name}.txt"; then
    echo "${image}: no HIGH or CRITICAL finding with a fix"
  else
    failed+=("$image")
  fi
done

if [[ ${#failed[@]} -gt 0 ]]; then
  echo "images with HIGH or CRITICAL findings that have a fix: ${failed[*]}" >&2
  exit 1
fi
echo "all ${#images[@]} images passed"
