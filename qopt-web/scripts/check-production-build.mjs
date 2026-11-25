// Fails when a build on the real API (dist/) contains the mock API: the Mock Service Worker script, its code, or the
// demo sign-in page (B12, docs/frontend/README.md). Run after `npm run build`:
//
//   node scripts/check-production-build.mjs [dist]
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';

const root = process.argv[2] ?? 'dist';
// Strings that only the mock bundles contain: MSW's log prefix and worker script, the handler module of the mock
// API, and the demo identity (src/mocks/identity.ts).
const markers = ['[MSW]', 'mockServiceWorker', 'setupWorker', 'qopt.mock.session', 'Mock API is on'];

function files(dir) {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    return statSync(path).isDirectory() ? files(path) : [path];
  });
}

const problems = [];
for (const path of files(root)) {
  const name = relative(root, path);
  if (name === 'mockServiceWorker.js') {
    problems.push(`${name}: the Mock Service Worker script is in the build`);
    continue;
  }
  // source maps are not published (Dockerfile) and name every source file
  if (!/\.(js|html|css)$/.test(name)) continue;
  const text = readFileSync(path, 'utf8');
  for (const marker of markers) {
    if (text.includes(marker)) problems.push(`${name}: contains "${marker}"`);
  }
}

if (problems.length > 0) {
  console.error(`The build in ${root} contains the mock API:\n  ${problems.join('\n  ')}`);
  process.exit(1);
}
console.log(`${root}: no mock API in the build`);
