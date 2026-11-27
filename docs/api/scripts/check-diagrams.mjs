// Renders every Mermaid block of the Markdown in docs/api with mermaid-cli and fails on a syntax error, which the site
// build would not notice (diagrams are drawn in the browser). Chrome: CHROME_PATH or /usr/bin/google-chrome.
import { execFileSync } from 'node:child_process';
import { mkdtempSync, readFileSync, readdirSync, statSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, relative } from 'node:path';

const chrome = process.env.CHROME_PATH ?? '/usr/bin/google-chrome';
const work = mkdtempSync(join(tmpdir(), 'qopt-diagrams-'));
const config = join(work, 'puppeteer.json');
writeFileSync(config, JSON.stringify({ executablePath: chrome, args: ['--no-sandbox'] }));

function markdown(dir) {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (['node_modules', 'public', '.vitepress', 'lint-tests'].includes(name)) return [];
    if (statSync(path).isDirectory()) return markdown(path);
    return name.endsWith('.md') ? [path] : [];
  });
}

let count = 0;
const failed = [];
for (const file of markdown('.')) {
  const blocks = [...readFileSync(file, 'utf8').matchAll(/```mermaid\n([\s\S]*?)```/g)].map((m) => m[1]);
  blocks.forEach((block, i) => {
    count += 1;
    const input = join(work, `d${count}.mmd`);
    writeFileSync(input, block);
    try {
      execFileSync('npx', ['mmdc', '-q', '-p', config, '-i', input, '-o', join(work, `d${count}.svg`)],
        { stdio: 'pipe' });
    } catch (error) {
      const message = String(error.stderr).split('\n').find((line) => line.includes('Error')) ?? 'render failed';
      failed.push(`${relative('.', file)} diagram ${i + 1}: ${message}`);
    }
  });
}
if (failed.length > 0) {
  console.error(failed.join('\n'));
  process.exit(1);
}
console.log(`all ${count} Mermaid diagrams render`);
