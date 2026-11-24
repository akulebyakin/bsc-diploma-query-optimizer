#!/bin/sh
# Makes the reference images of e2e/adaptive/visual.spec.ts on Linux, as in CI (fonts render differently on macOS
# and Windows). Needs Docker. The demo build is served on the host; the tests run in the Playwright container and
# reach it through a port forward on the container's localhost (the mock API's service worker needs localhost).
set -eu
cd "$(dirname "$0")/.."
VERSION=$(node -p "require('@playwright/test/package.json').version")
npm run build:demo
npx vite preview --port 4173 --strictPort --host 0.0.0.0 &
SERVER=$!
trap 'kill $SERVER' EXIT
sleep 2
FORWARD="require('net').createServer((c)=>{const u=require('net').connect(4173,'host.docker.internal');c.pipe(u);u.pipe(c);c.on('error',()=>u.destroy());u.on('error',()=>c.destroy());}).listen(4173,'127.0.0.1')"
docker run --rm --ipc=host --add-host=host.docker.internal:host-gateway \
  -e QOPT_E2E_BASE_URL=http://localhost:4173 -e VISUAL=1 \
  -v "$PWD":/work -w /work "mcr.microsoft.com/playwright:v$VERSION-noble" \
  sh -c "node -e \"$FORWARD\" & sleep 1; npx playwright test e2e/adaptive/visual.spec.ts --update-snapshots=all $*"
