#!/usr/bin/env bash
# Regenerate docs/ux/UX_Design_Specification_Kulebiakin_Andrei.pdf from docs/ux/ux-specification.md.
# Needs: python3 (standard library only) and Google Chrome or Chromium (headless printing). No network access.
# Usage: docs/ux/tools/export_pdf.sh   (set CHROME=/path/to/chrome if it is not found automatically)
set -euo pipefail

TOOLS="$(cd "$(dirname "$0")" && pwd)"
UX="$(cd "$TOOLS/.." && pwd)"
OUT="$UX/UX_Design_Specification_Kulebiakin_Andrei.pdf"
HTML="$UX/.ux-specification.print.html"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK" "$HTML"' EXIT

if [[ -z "${CHROME:-}" ]]; then
  for c in "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" \
           "/Applications/Chromium.app/Contents/MacOS/Chromium" google-chrome chromium chromium-browser; do
    if command -v "$c" >/dev/null 2>&1 || [[ -x "$c" ]]; then CHROME="$c"; break; fi
  done
fi
[[ -n "${CHROME:-}" ]] || { echo "Chrome or Chromium not found; set CHROME" >&2; exit 1; }

DATE="$(git -C "$UX" log -1 --format=%cd --date=format:'%d %B %Y' -- ux-specification.md 2>/dev/null || date +'%d %B %Y')"

print_pdf() {
  "$CHROME" --headless=new --disable-gpu --no-pdf-header-footer --generate-pdf-document-outline \
    --allow-file-access-from-files --virtual-time-budget=10000 \
    --print-to-pdf="$1" "file://$HTML" >/dev/null 2>&1
}

# Pass 1 without page numbers, then repeat until the table of contents is stable (normally 2 passes).
echo '{}' > "$WORK/pages.json"
for pass in 1 2 3 4; do
  python3 "$TOOLS/md2html.py" "$UX/ux-specification.md" "$HTML" "$WORK/pages.json" "$DATE"
  print_pdf "$WORK/pass.pdf"
  python3 "$TOOLS/pdf_pages.py" "$WORK/pass.pdf" "$WORK/new.json" >/dev/null
  if cmp -s "$WORK/new.json" "$WORK/pages.json"; then break; fi
  cp "$WORK/new.json" "$WORK/pages.json"
done
cp "$WORK/pass.pdf" "$OUT"
python3 "$TOOLS/pdf_pages.py" "$OUT" "$WORK/final.json"
echo "Written: $OUT ($(du -h "$OUT" | cut -f1))"
