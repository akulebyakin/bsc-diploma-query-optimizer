// Prepares public/ for the documentation site: the two OpenAPI documents rendered as standalone pages by Redocly
// (`redocly build-docs`) and the example files, which the pages link to. public/ is generated, not committed.
import { execFileSync } from 'node:child_process';
import { cpSync, mkdirSync, rmSync } from 'node:fs';

rmSync('public', { recursive: true, force: true });
mkdirSync('public/reference', { recursive: true });
const pages = [
  ['openapi.yaml', 'public/reference/web-api.html'],
  ['reference/ingest.openapi.yaml', 'public/reference/ingest-api.html'],
];
for (const [source, target] of pages) {
  execFileSync('npx', ['redocly', 'build-docs', source, '--output', target], { stdio: 'inherit' });
}
// the web API references its examples relatively (./examples/...): keep them next to the rendered page and at /examples
cpSync('examples', 'public/reference/examples', { recursive: true });
cpSync('examples', 'public/examples', { recursive: true });
cpSync('openapi.yaml', 'public/openapi.yaml');
cpSync('reference/ingest.openapi.yaml', 'public/ingest.openapi.yaml');
