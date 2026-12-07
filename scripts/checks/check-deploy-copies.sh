#!/usr/bin/env bash
# Coolify copies only deploy/ to the production server, so a file that deploy/compose.prod.yml mounts and that has
# its source elsewhere in the repository is kept as a copy inside deploy/ (docs/backend/deployment.md section 8).
# This check fails when a copy differs from its source. To update a copy: cp SOURCE COPY.
set -euo pipefail
cd "$(dirname "$0")/../.."

# "source copy" pairs
pairs=(
  "docs/database/sql/01_roles.sql deploy/db-init/sql/01_roles.sql"
)

failed=0
for pair in "${pairs[@]}"; do
  read -r source copy <<<"$pair"
  if cmp -s "$source" "$copy"; then
    echo "ok   $copy equals $source"
  else
    echo "::error file=${copy}::${copy} differs from ${source}; run: cp ${source} ${copy}"
    failed=1
  fi
done
exit "$failed"
