// Screens of SC2 (and the SC3 decision) for the heuristic evaluation and the walkthrough of 09-exploratory-and-heuristic.md,
// on the compose stack that scripts/testing/api/run-newman.sh leaves running with KEEP=1. Signs in as the first
// administrator (as ../retest/retest-ui.mjs), gives the own account the roles Developer and Tech lead (I-13 keeps
// Administrator), then walks SC2: Problems -> problem pane -> Verify -> progress -> result -> decision dialog.
// Records the time of each step and the visible texts in steps.json; screenshots at 1440 px next to this file.
//
// Usage (from the repository root): node docs/testing/qa/evidence/cycle-2/heuristic/capture.mjs <env file>
import { createRequire } from 'node:module';
import { randomBytes } from 'node:crypto';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const require = createRequire(join(here, '../../../../../../qopt-web/package.json'));
const { chromium } = require('@playwright/test');
const envFile = process.argv[2];
const env = Object.fromEntries(readFileSync(envFile, 'utf8').split('\n').filter((l) => /^[A-Z_]+=/.test(l))
  .map((l) => [l.slice(0, l.indexOf('=')), l.slice(l.indexOf('=') + 1)]));
const base = env.QOPT_PUBLIC_URL;
const steps = [];
const started = Date.now();

const browser = await chromium.launch();
const page = await browser.newPage({ baseURL: base, viewport: { width: 1440, height: 900 } });
const main = async () => (await page.locator('main').innerText()).replace(/\s+/g, ' ');
async function step(id, what, action) {
  const t0 = Date.now();
  await action();
  await page.waitForTimeout(700);
  await page.screenshot({ path: join(here, `${id}.png`), fullPage: true });
  steps.push({ id, what, url: new URL(page.url()).pathname + new URL(page.url()).search,
    secondsFromStart: Math.round((t0 - started) / 1000), seconds: Math.round((Date.now() - t0) / 100) / 10,
    text: (await main()).slice(0, 600) });
}

// sign-in through Keycloak (the replaced password is kept next to the env file, mode 600)
const kept = `${envFile}.admin`;
await page.goto('/sign-in');
await page.getByRole('link', { name: 'Continue to sign in' }).click();
await page.locator('#username').fill(env.QOPT_ADMIN_USER);
await page.locator('#password').fill(existsSync(kept) ? readFileSync(kept, 'utf8') : env.QOPT_ADMIN_PASSWORD);
await page.locator('#kc-login').click();
const update = page.locator('#kc-passwd-update-form');
await update.or(page.locator('main')).first().waitFor();
if (await update.isVisible()) {
  const replacement = randomBytes(18).toString('base64url');
  writeFileSync(kept, replacement, { mode: 0o600 });
  await page.locator('#password-new').fill(replacement);
  await page.locator('#password-confirm').fill(replacement);
  await update.locator('[type=submit]').first().click();
}
await page.waitForURL((url) => url.origin === new URL(base).origin);
const me = (await (await page.request.get('/api/v1/session')).json()).id;
const xsrf = (await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')?.value ?? '';
await page.request.put(`/api/v1/users/${me}/roles`, {
  data: { roles: ['ADMINISTRATOR', 'DEVELOPER', 'TECH_LEAD'] }, headers: { 'X-XSRF-TOKEN': xsrf } });
await page.goto('/sign-in');
await page.getByRole('link', { name: 'Continue to sign in' }).click();
await page.waitForURL((url) => url.origin === new URL(base).origin && !url.pathname.startsWith('/sign-in'));

const project = (await (await page.request.get('/api/v1/projects')).json())[0].id;

await step('h01-problems', 'SC2.1 Problems of the project, sorted by share of time', () =>
  page.goto(`/projects/${project}/problems`).then(() => page.getByText('Full scan of owners').first().waitFor()));
await step('h02-problem-pane', 'SC2.2 Select the most expensive full scan: detail pane', async () => {
  await page.getByText('Full scan of owners').first().click();
  await page.getByRole('link', { name: /Verify/ }).first().waitFor();
});
await step('h03-verify-form', 'SC2.3 Verify: change, workload, copy, scenario, runs', async () => {
  await page.getByRole('link', { name: /Verify/ }).first().click();
  await page.getByRole('button', { name: 'Start verification' }).waitFor();
});
await step('h04-runs-out-of-range', 'SC2.3 enter 5 runs (V-08)', async () => {
  const runs = page.getByLabel(/Runs per variant/);
  await runs.fill('5');
  await page.getByRole('button', { name: 'Start verification' }).click();
});
await step('h05-progress', 'SC2.4 Start with 30 runs: progress page', async () => {
  const runs = page.getByLabel(/Runs per variant/);
  await runs.fill('30');
  await page.getByRole('button', { name: 'Start verification' }).click();
  await page.waitForURL(/verifications\/\d+/);
});
await step('h06-result', 'SC2.5 The page switches to the result in place', () =>
  page.getByText(/Verdict|Improves|Inconclusive|Neutral|Degrades/).first().waitFor({ timeout: 180_000 }));
await step('h07-plans', 'SC3.3 Expand "Execution plans before and after"', async () => {
  const toggle = page.getByRole('button', { name: /Execution plans before and after/ });
  if (await toggle.count()) await toggle.first().click();
});
await step('h08-reject-dialog', 'SC3.4 Reject with a 9-character reason (V-10)', async () => {
  await page.getByRole('button', { name: 'Reject' }).first().click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel(/Reason/).fill('too short');
  await dialog.getByRole('button', { name: 'Reject' }).click();
});
await browser.close();
writeFileSync(join(here, 'steps.json'), JSON.stringify({ date: new Date(started).toISOString(), steps }, null, 1) + '\n');
for (const s of steps) console.log(`${s.secondsFromStart}s ${s.id} (${s.seconds}s) ${s.what}`);
