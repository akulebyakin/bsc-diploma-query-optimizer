#!/usr/bin/env bash
# Render every Mermaid source in this folder to SVG and PNG. Needs @mermaid-js/mermaid-cli (mmdc).
set -euo pipefail
cd "$(dirname "$0")"
for f in *.mmd; do
  mmdc -q -c mermaid-config.json -b white -i "$f" -o "${f%.mmd}.svg"
  mmdc -q -c mermaid-config.json -b white -s 2 -i "$f" -o "${f%.mmd}.png"
done
