// End-to-end walk through the qopt web interface against the local stack (Vite on 5174, services from the IDE).
// Usage: node qa.mjs <command> [args...]; screenshots go to $SHOTS, videos to $VIDEOS.
import { createRequire } from 'node:module';
import { readFileSync, mkdirSync, renameSync } from 'node:fs';
import path from 'node:path';

// repository root; run from it or set QOPT_REPO
const REPO = process.env.QOPT_REPO ?? process.cwd();

const require = createRequire(`${REPO}/qopt-web/package.json`);
const { chromium } = require('playwright');

const BASE = 'http://localhost:5174';
const SHOTS = process.env.SHOTS ?? path.resolve('shots');
const VIDEOS = process.env.VIDEOS ?? path.resolve('videos');
mkdirSync(SHOTS, { recursive: true });
mkdirSync(VIDEOS, { recursive: true });
const PRIVATE = `${REPO}/private`;
const tester = process.env.QA_USER === 'tester';
const testerFile = tester ? readFileSync(`${PRIVATE}/qa-tester-password.txt`, 'utf8') : '';
const field = (name) => testerFile.match(new RegExp(`^${name}=(.*)$`, 'm'))[1];
const username = tester ? 'qa.tester@example.org' : 'admin@example.org';
const password = tester ? field('password')
  : readFileSync(`${PRIVATE}/admin-password.txt`, 'utf8').trim().split('\n').at(-1).trim();

const [command, ...args] = process.argv.slice(2);
const video = process.env.VIDEO_NAME;
const browser = await chromium.launch({ headless: true, slowMo: video ? 150 : 0 });
const context = await browser.newContext({
  viewport: { width: 1440, height: 900 },
  ...(video ? { recordVideo: { dir: VIDEOS, size: { width: 1440, height: 900 } } } : {}),
});
const page = await context.newPage();
const pause = (ms) => (video ? page.waitForTimeout(ms) : Promise.resolve());

async function shot(name, fullPage = true) {
  await page.waitForLoadState('networkidle').catch(() => {});
  await page.screenshot({ path: path.join(SHOTS, `${name}.png`), fullPage });
  console.error(`shot ${name}`);
}

async function signIn() {
  await page.goto(`${BASE}/projects`);
  const signInLink = page.getByRole('link', { name: 'Continue to sign in' });
  await Promise.race([
    signInLink.waitFor({ timeout: 15000 }),
    page.getByRole('heading', { name: 'Projects' }).waitFor({ timeout: 15000 }),
  ]);
  if (await signInLink.isVisible()) {
    await page.getByRole('link', { name: 'Continue to sign in' }).click();
    await page.locator('#username').fill(username);
    await page.locator('#password').fill(password);
    await page.locator('#kc-login').click();
    await page.waitForURL(/localhost:5174\/|password|login-actions/);
    if (tester && (await page.locator('#kc-error-message, .kc-feedback-text, #input-error').count()) > 0) {
      // first sign-in: the permanent password is not set yet, use the temporary one and replace it
      await page.locator('#password').fill(field('temporary'));
      await page.locator('#kc-login').click();
    }
    if (await page.locator('#password-new').isVisible().catch(() => false)) {
      await page.locator('#password-new').fill(password);
      await page.locator('#password-confirm').fill(password);
      await page.locator('[type=submit]').first().click();
    }
    await page.waitForURL(/localhost:5174\/(projects|$)/);
  }
}

async function hideKey() {
  // the access key and the settings block are blurred in screenshots: keys are secrets even locally
  await page.addStyleTag({ content: '#access-key, pre, code { filter: blur(5px); }' });
}

// Calls the JSON API from the signed-in page (session cookie plus the XSRF header), as the SPA does.
async function api(method, p, body) {
  return page.evaluate(async ({ method, p, body }) => {
    if (!/XSRF-TOKEN=/.test(document.cookie)) await fetch('/api/v1/session', { credentials: 'same-origin' });
    const m = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/);
    const r = await fetch(`/api/v1${p}`, {
      method,
      credentials: 'same-origin',
      headers: { Accept: 'application/json', 'Content-Type': 'application/json',
        'X-XSRF-TOKEN': m ? decodeURIComponent(m[1]) : '' },
      body: body ?? undefined,
    });
    const text = await r.text();
    return { status: r.status, xsrf: Boolean(m), body: text ? JSON.parse(text) : null };
  }, { method, p, body });
}

const commands = {
  async rawget(url) {
    const r = await context.request.get(url);
    console.log(r.status(), (await r.text()).slice(0, 500));
  },
  async api(method, p, body) {
    console.log(JSON.stringify(await api(method, p, body), null, 1));
  },
  // addSnapshot <projectId> <fileName> <shotName>
  async addSnapshot(projectId, fileName, shotName) {
    await page.goto(`${BASE}/projects/${projectId}/settings/database-copies`);
    await page.getByRole('button', { name: /Add|Register/ }).first().click();
    await page.getByLabel('File name').fill(fileName);
    await pause(500);
    if (shotName) await shot(`${shotName}-dialog`, false);
    await page.locator('button[form="add-snapshot"]').click();
    await page.getByRole('cell', { name: fileName }).waitFor({ timeout: 120000 });
    await pause(800);
    if (shotName) await shot(shotName);
  },
  // verify <projectId> <suggestionId> <prefix> [workloadIndex]: fills the form, starts, waits, screenshots result
  async verify(projectId, suggestionId, prefix, workloadIndex = 'last', runs) {
    await page.goto(`${BASE}/projects/${projectId}/suggestions/${suggestionId}/verify`);
    const workload = page.getByLabel('Workload');
    await workload.waitFor();
    const options = await workload.locator('option').evaluateAll((os) => os.map((o) => o.value).filter(Boolean));
    // the longest period has the most recorded requests
    await workload.selectOption(workloadIndex === 'last' ? options.at(-1) : options[Number(workloadIndex)]);
    const copy = page.getByLabel('Database copy');
    const copies = await copy.locator('option').evaluateAll((os) => os.map((o) => o.value).filter(Boolean));
    await copy.selectOption(copies.at(-1));
    if (runs) await page.getByLabel('Runs per variant').fill(String(runs));
    await pause(800);
    await shot(`${prefix}-a-form`);
    await page.getByRole('button', { name: 'Start verification' }).click();
    await page.waitForURL(/verifications\/\d+/);
    const verificationId = Number(page.url().match(/verifications\/(\d+)/)[1]);
    await pause(1500);
    await shot(`${prefix}-b-running`);
    let status;
    for (let i = 0; i < 180; i += 1) {
      status = (await api('GET', `/verifications/${verificationId}`)).body.status;
      if (!['QUEUED', 'RUNNING'].includes(status)) break;
      await page.waitForTimeout(5000);
    }
    await page.reload();
    await page.waitForLoadState('networkidle');
    await pause(2000);
    await shot(`${prefix}-c-result`);
    const result = status === 'DONE' ? (await api('GET', `/verifications/${verificationId}/result`)).body : null;
    const v = (await api('GET', `/verifications/${verificationId}`)).body;
    console.log(JSON.stringify({ verificationId, status, failureReason: v.failureReason ?? null,
      verdict: result?.verdict, ratio: result?.ratio, ciLower: result?.ciLower, ciUpper: result?.ciUpper,
      baselineCv: result?.baselineCv, before: result?.before, after: result?.after }));
  },
  // decide <projectId> <verificationId> <accept|reject> <prefix> [reason]
  async decide(projectId, verificationId, decision, prefix, reason) {
    await page.goto(`${BASE}/projects/${projectId}/verifications/${verificationId}`);
    await page.waitForLoadState('networkidle');
    if (decision === 'accept') {
      await page.getByRole('button', { name: 'Accept', exact: true }).click();
      await pause(800);
      await shot(`${prefix}-a-dialog`, false);
      await page.locator('button[form="accept-form"]').click();
    } else {
      await page.getByRole('button', { name: 'Reject', exact: true }).click();
      await page.getByLabel('Reason').fill(reason);
      await pause(800);
      await shot(`${prefix}-a-dialog`, false);
      await page.locator('button[form="reject-form"]').click();
    }
    await page.waitForTimeout(2000);
    await shot(`${prefix}-b-decided`);
  },
  // walkthrough: the whole story on the recorded data, for the video
  async walkthrough() {
    const step = async (p, ms = 2500) => {
      await page.goto(`${BASE}${p}`);
      await page.waitForLoadState('networkidle');
      await page.waitForFunction(() => !document.querySelector('[aria-busy="true"]'), null, { timeout: 15000 })
        .catch(() => {});
      await page.waitForTimeout(ms);
    };
    await step('/projects', 3000);
    await shot('90-walk-projects');
    await step('/projects/2/problems?period=24h', 3500);
    await page.getByText('Repeated queries on visits').first().click().catch(() => {});
    await page.waitForTimeout(3000);
    await shot('91-walk-d1-n-plus-one-pane');
    await step('/projects/3/problems?period=24h', 3000);
    await page.getByText('Full scan of visits').first().click();
    await page.waitForTimeout(3500);
    await page.mouse.wheel(0, 400);
    await page.waitForTimeout(2000);
    await step('/projects/3/suggestions', 3000);
    await shot('92-walk-d2-suggestions');
    await step('/projects/3/verifications', 3000);
    await shot('93-walk-d2-verifications');
    await step('/projects/3/verifications/7', 4000);
    await page.getByText('Execution plans before and after').click();
    await page.waitForTimeout(2500);
    await shot('94-walk-d2-plans');
    await page.getByText('Conditions of the run').click();
    await page.waitForTimeout(2500);
    await shot('95-walk-d2-conditions');
    await page.mouse.wheel(0, 800);
    await page.waitForTimeout(3000);
  },
  // analyse <projectId>: asks for an analysis now and waits until a run that started later has finished
  async analyse(projectId) {
    const req = await api('POST', `/projects/${projectId}/analyses`);
    console.error(`analyses: ${req.status}`);
    const requestedAt = req.body?.requestedAt ?? new Date().toISOString();
    for (let i = 0; i < 100; i += 1) {
      const latest = await api('GET', `/projects/${projectId}/analyses/latest`);
      if (latest.status === 200 && latest.body.startedAt > requestedAt && latest.body.finishedAt) {
        console.log(JSON.stringify(latest.body));
        return;
      }
      await page.waitForTimeout(5000);
    }
    throw new Error('analysis did not finish in 10 minutes');
  },
  // register <name>: prints {"id":..,"key":..} on stdout
  async register(name, shotName) {
    await page.goto(`${BASE}/projects`);
    await page.getByRole('button', { name: 'Register project' }).first().click();
    await page.getByLabel('Project name').fill(name);
    await pause(500);
    await page.getByRole('button', { name: 'Register', exact: true }).click();
    const keyInput = page.locator('#access-key');
    await keyInput.waitFor();
    const key = await keyInput.inputValue();
    if (shotName) {
      await hideKey();
      await shot(shotName, false);
    }
    await page.getByRole('button', { name: 'Copy' }).click().catch(() => {});
    await page.getByRole('button', { name: 'Continue to connection steps' }).click();
    await page.waitForURL(/settings\/connection/);
    const id = Number(page.url().match(/projects\/(\d+)/)[1]);
    if (shotName) await shot(`${shotName}-connection`);
    console.log(JSON.stringify({ id, key }));
  },
  // visit <path> <shotName> [fullPage]
  async visit(p, shotName, full = 'true') {
    await page.goto(`${BASE}${p}`);
    await page.waitForLoadState('networkidle');
    await page.waitForFunction(() => !document.querySelector('[aria-busy="true"]'), null, { timeout: 15000 })
      .catch(() => {});
    await page.waitForTimeout(1500);
    if (shotName) await shot(shotName, full === 'true');
  },
  // tour <projectId> <prefix>: projects, connection, problems, every problem, suggestions, verifications
  async tour(projectId, prefix) {
    await commands.visit('/projects', `${prefix}-01-projects`);
    await commands.visit(`/projects/${projectId}/settings/connection`, `${prefix}-02-connection`);
    await commands.visit(`/projects/${projectId}/problems?period=24h`, `${prefix}-03-problems`);
    const links = await page.locator(`a[href^="/projects/${projectId}/problems/"]`).evaluateAll((as) =>
      [...new Set(as.map((a) => a.getAttribute('href')))]);
    let i = 0;
    for (const href of links) {
      i += 1;
      await commands.visit(href, `${prefix}-04-problem-${i}`);
    }
    await commands.visit(`/projects/${projectId}/suggestions`, `${prefix}-05-suggestions`);
    await commands.visit(`/projects/${projectId}/verifications`, `${prefix}-06-verifications`);
    console.log(JSON.stringify({ problems: links }));
  },
};

try {
  await signIn();
  if (!commands[command]) throw new Error(`unknown command ${command}`);
  await commands[command](...args);
} finally {
  const v = page.video();
  await context.close();
  if (v && video) renameSync(await v.path(), path.join(VIDEOS, `${video}.webm`));
  await browser.close();
}
