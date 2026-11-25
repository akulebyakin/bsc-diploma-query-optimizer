/**
 * Prints the content security policy sources for the inline scripts of a built index.html, e.g.
 * 'sha256-abc...=', separated by spaces. Used by the Dockerfile to fill nginx/security-headers.conf, so that the
 * policy always matches the build. Fails when the document has an inline <style> or an inline event handler, which
 * the policy (style-src 'self', no 'unsafe-inline') would block.
 *
 * Usage: node scripts/csp-hashes.mjs dist/index.html
 */
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';

const file = process.argv[2] ?? 'dist/index.html';
const html = readFileSync(file, 'utf8');

if (/<style[\s>]/i.test(html)) {
  console.error(`${file}: inline <style> found; the policy allows style sheets from the origin only`);
  process.exit(1);
}
if (/\son[a-z]+\s*=/i.test(html.replace(/<script[\s\S]*?<\/script>/gi, ''))) {
  console.error(`${file}: inline event handler attribute found; the policy blocks it`);
  process.exit(1);
}

const sources = [];
for (const match of html.matchAll(/<script(\s[^>]*)?>([\s\S]*?)<\/script>/gi)) {
  const attributes = match[1] ?? '';
  if (/\ssrc\s*=/i.test(attributes)) continue;
  const digest = createHash('sha256').update(match[2], 'utf8').digest('base64');
  sources.push(`'sha256-${digest}'`);
}
process.stdout.write(sources.join(' '));
