// UI retest of E2E-1, E2E-4, E2E-5, E2E-6 and E2E-7 (manual-check-2026-11-30.md, section 3) on the compose stack that
// scripts/testing/api/run-newman.sh leaves running with KEEP=1 (project, N+1 and index suggestions, one finished
// verification). Signs in as the first administrator through Keycloak, as e2e/system/support/keycloak.ts does; the
// temporary password is read from the stack's env file and replaced by a random one, and neither is printed.
//
// Usage (from the repository root): node docs/testing/qa/evidence/cycle-2/retest/retest-ui.mjs <env file> [base URL]
// Writes PNG screenshots and results.json (the checked texts, pass or fail per check) next to this file.
import { createRequire } from 'node:module';
import { randomBytes } from 'node:crypto';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const require = createRequire(join(here, '../../../../../../qopt-web/package.json'));
const { chromium } = require('@playwright/test');

const env = Object.fromEntries(
  readFileSync(process.argv[2], 'utf8')
    .split('\n')
    .filter((l) => /^[A-Z_]+=/.test(l))
    .map((l) => [l.slice(0, l.indexOf('=')), l.slice(l.indexOf('=') + 1)]),
);
const base = process.argv[3] ?? env.QOPT_PUBLIC_URL;
const results = [];
const check = (defect, name, passed, observed) => results.push({ defect, name, passed: Boolean(passed), observed });

const browser = await chromium.launch();
const page = await browser.newPage({ baseURL: base, viewport: { width: 1440, height: 900 } });
const shot = (name) => page.screenshot({ path: join(here, `${name}.png`), fullPage: true });
const text = async () => (await page.locator('main').innerText()).replace(/\s+/g, ' ');

// sign in through Keycloak; the first administrator is asked for a new password
await page.goto('/sign-in');
await page.getByRole('link', { name: 'Continue to sign in' }).click();
await page.locator('#username').fill(env.QOPT_ADMIN_USER);
// after the first run the temporary password is replaced; the replacement is kept next to the env file (private
// temporary folder of run-newman.sh, mode 600), never in the repository
const kept = `${process.argv[2]}.admin`;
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

const api = async (path) => (await page.request.get(`/api/v1${path}`)).json();
const project = (await api('/projects'))[0].id;
const suggestions = (await api(`/projects/${project}/suggestions`)).items;
const nPlusOne = suggestions.find((s) => s.kind === 'N_PLUS_ONE_FIX');
const index = suggestions.find((s) => s.kind === 'CREATE_INDEX');
const verification = (await api(`/projects/${project}/verifications`)).items[0];

// E2E-1: the N+1 problem opens with its suggestion (was: 500 and an empty pane)
await page.goto(`/projects/${project}/problems/${nPlusOne.problemId}`);
await page.getByText('Repeated queries on visits').first().waitFor();
await page.waitForTimeout(500);
let t = await text();
check('E2E-1', 'N+1 problem shows its suggestion with code', /@BatchSize\(size = 32\)/.test(t), t.match(/.{0,60}@BatchSize.{0,40}/)?.[0]);
await shot('e2e-1-n-plus-one-problem');

// E2E-4: unknown problem and unknown suggestion show an error state, not an empty pane or a heading only
await page.goto(`/projects/${project}/problems/999999`);
await page.waitForTimeout(1500);
t = await text();
check('E2E-4', 'unknown problem shows an error message', /not found|does not exist|Could not load/i.test(t), t.slice(0, 200));
await shot('e2e-4-unknown-problem');
// the Verify page needs the Developer role (UX spec 3.3): the administrator adds it to the own account (I-13 keeps
// Administrator), is signed out (I-14) and signs in again through the Keycloak session
const me = (await api('/session')).id;
const xsrf = (await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')?.value;
const roles = await page.request.put(`/api/v1/users/${me}/roles`, {
  data: { roles: ['ADMINISTRATOR', 'DEVELOPER'] }, headers: { 'X-XSRF-TOKEN': xsrf ?? '' } });
check('setup', 'administrator gets the Developer role', roles.ok(), roles.status());
await page.goto('/sign-in');
await page.getByRole('link', { name: 'Continue to sign in' }).click();
await page.waitForURL((url) => url.origin === new URL(base).origin && !url.pathname.startsWith('/sign-in'));
await page.goto(`/projects/${project}/suggestions/999999/verify`);
await page.waitForTimeout(1500);
t = await text();
check('E2E-4', 'Verify page of an unknown suggestion shows an error message', /not found|does not exist|Could not load/i.test(t), t.slice(0, 200));
await shot('e2e-4-unknown-suggestion-verify');

// E2E-5 and E2E-7: result header names the workload; the speedup is 1 / ratio of geometric means
const result = await api(`/verifications/${verification.id}/result`);
await page.goto(`/projects/${project}/verifications/${verification.id}`);
await page.getByText(/Workload/).first().waitFor();
await page.waitForTimeout(500);
t = await text();
const header = t.match(/Workload:.{0,90}/)?.[0];
check('E2E-5', 'header names the workload, no "null"', header && !/null/.test(header) && /recorded requests/i.test(header), header);
const speedup = t.match(/Speedup \(geometric mean\)\s*([0-9.]+)\s*x/i);
const expected = 1 / result.ratio;
check('E2E-7', 'speedup label is "Speedup (geometric mean)" and equals 1 / ratio', speedup && Math.abs(Number(speedup[1]) - expected) < 0.06 * expected,
  { shown: speedup?.[0], oneOverRatio: Number(expected.toFixed(2)) });
await shot('e2e-5-7-verification-result');

// E2E-7: the Suggestions list shows the same speedup; E2E-6: the index is listed once with "and 1 more"
await page.goto(`/projects/${project}/suggestions`);
await page.getByText(/Sequential scan on public.owners/).first().waitFor();
await page.waitForTimeout(500);
t = await text();
const listSpeedup = t.match(/([0-9.]+)\s*x faster|([0-9.]+)\s*x\b/);
check('E2E-7', 'Suggestions list speedup equals the result page', listSpeedup && speedup && t.includes(speedup[1]), listSpeedup?.[0]);
check('E2E-6', 'the index suggestion is listed once', (t.match(/Sequential scan on public\.owners/g) ?? []).length === 1,
  { listed: (t.match(/Sequential scan on public\.owners/g) ?? []).length, problemIds: index.problemIds });
check('E2E-6', 'the list says it addresses another problem ("and 1 more")', /and 1 more/.test(t), t.match(/.{0,40}and 1 more.{0,20}/)?.[0]);
await shot('e2e-6-7-suggestions');

// E2E-7: registering a project; the breadcrumb of the connection page never says "the application"
await page.goto('/projects');
await page.getByRole('button', { name: 'Register project' }).click();
const form = page.getByRole('dialog', { name: 'Register project' });
await form.getByLabel('Project name').fill(`retest-${Date.now()}`);
await form.getByRole('button', { name: 'Register' }).click();
const keyDialog = page.getByRole('dialog', { name: 'Project registered' });
await keyDialog.getByRole('button', { name: 'Copy', exact: true }).click();
await keyDialog.getByRole('button', { name: 'Continue to connection steps' }).click();
await page.locator('nav[aria-label="Breadcrumb"]').waitFor();
await page.waitForTimeout(500);
const crumbs = (await page.locator('nav[aria-label="Breadcrumb"]').allInnerTexts()).join(' ').replace(/\s+/g, ' ');
check('E2E-7', 'breadcrumb after registration does not say "the application"', crumbs.length > 0 && !/the application/i.test(crumbs), crumbs);
await shot('e2e-7-connection-breadcrumb');

await browser.close();
writeFileSync(join(here, 'results.json'), JSON.stringify({ base: 'compose stack of run-newman.sh (KEEP=1)', date: new Date().toISOString(), results }, null, 1) + '\n');
for (const r of results) console.log(`${r.passed ? 'PASS' : 'FAIL'} ${r.defect} ${r.name}: ${JSON.stringify(r.observed)}`);
process.exit(results.every((r) => r.passed) ? 0 : 1);
