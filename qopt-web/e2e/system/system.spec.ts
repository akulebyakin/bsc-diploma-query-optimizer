import { expect, test, type Browser, type BrowserContext, type Page } from '@playwright/test';
import {
  AppShell,
  ProblemDetails,
  ProblemsPage,
  ProjectsPage,
  RegisterProjectDialog,
  VerificationPage,
  VerifyPage,
} from '../pages';
import { SessionApi } from './support/api';
import { newPassword, systemEnv } from './support/env';
import { signInThroughKeycloak } from './support/keycloak';
import { spikeBatches } from './support/petclinic';

/**
 * System test (B12): the production SPA on qopt-api, qopt-ingest and qopt-worker of the Docker Compose stack, with
 * sign-in through Keycloak. The steps run in order in one browser and build on each other.
 */
test.describe.configure({ mode: 'serial' });

interface CurrentUser {
  email: string;
  roles: string[];
}

interface AnalysisSummary {
  fullScanStatus: string;
  problemsDetected: number;
  snapshotId: number | null;
}

interface ProblemDetail {
  id: number;
  title: string;
  query: string;
}

interface Verification {
  id: number;
  status: string;
}

let context: BrowserContext;
let page: Page;
const admin = { email: systemEnv.adminEmail, password: systemEnv.adminTemporaryPassword };
// a second account for the work the administrator may not do (database copy: DBA; verification: developer)
const engineer = {
  email: `engineer.${Date.now()}@example.org`,
  password: newPassword(),
  roles: ['DEVELOPER', 'TECH_LEAD', 'DBA'],
};
const project = { id: 0, name: `Spring PetClinic ${Date.now()}`, accessKey: '' };
const FINAL = ['DONE', 'FAILED', 'REFUSED', 'CANCELLED'];

async function openBrowser(browser: Browser): Promise<void> {
  context = await browser.newContext();
  page = await context.newPage();
}

test.beforeAll(async ({ browser }) => openBrowser(browser));
test.afterAll(async () => context.close());

test('the first administrator signs in through Keycloak and replaces the temporary password', async () => {
  // a guest is sent to SCR-01; the session check answers 204, not 401
  await page.goto('/');
  await expect(page).toHaveURL(/\/sign-in/);

  admin.password = await signInThroughKeycloak(page, admin.email, admin.password, newPassword());
  expect(admin.password, 'Keycloak asked for a new password').not.toBe(systemEnv.adminTemporaryPassword);

  const session = await SessionApi.of(page).get<CurrentUser>('/session');
  expect(session.email).toBe(admin.email);
  expect(session.roles).toContain('ADMINISTRATOR');
});

test('sign-out ends the session in the application and in Keycloak', async () => {
  await new AppShell(page).signOut();
  // the sign-out form posts _csrf to /logout; Keycloak's end-session endpoint returns to the application
  await expect(page.getByRole('heading', { level: 1, name: 'Query Optimizer' })).toBeVisible();
  expect((await page.context().request.get('/api/v1/session')).status()).toBe(204);

  // no single sign-on session is left: Keycloak shows its login form again; the new password works
  await signInThroughKeycloak(page, admin.email, admin.password, newPassword());
  expect((await SessionApi.of(page).get<CurrentUser>('/session')).email).toBe(admin.email);
});

test('the administrator registers PetClinic and adds an engineer', async () => {
  // SCR-03: the access key is shown once
  await page.goto('/projects');
  const projects = new ProjectsPage(page);
  await expect(projects.heading).toBeVisible();
  // a fresh installation has no project: the empty state offers the same action as the page header
  await projects.registerButton.first().click();
  const dialog = new RegisterProjectDialog(page);
  await expect(dialog.form).toBeVisible();
  await dialog.submit(project.name);
  await expect(dialog.keyDialog).toBeVisible();
  project.accessKey = await dialog.accessKey.inputValue();
  expect(project.accessKey.length).toBeGreaterThan(20);
  await dialog.continueButton.click();
  await expect(page).toHaveURL(/\/projects\/\d+\//);
  project.id = Number(/\/projects\/(\d+)\//.exec(page.url())?.[1]);

  // SCR-13 through the API: the account is created in Keycloak with a temporary password
  await SessionApi.of(page).post('/users', {
    email: engineer.email,
    fullName: 'System Engineer',
    roles: engineer.roles,
    temporaryPassword: engineer.password,
  });
  // the project is the administrator's own: the engineer opens it as a member (ADR 0073)
  await SessionApi.of(page).post(`/projects/${project.id}/members`, { email: engineer.email });
  await new AppShell(page).signOut();
  await expect(page.getByRole('heading', { level: 1, name: 'Query Optimizer' })).toBeVisible();
});

test('the engineer registers the database copy and the collector sends PetClinic batches', async ({
  playwright,
}) => {
  engineer.password = await signInThroughKeycloak(page, engineer.email, engineer.password, newPassword());
  const api = SessionApi.of(page);
  if (systemEnv.snapshotFile) {
    await api.post(`/projects/${project.id}/snapshots`, { fileName: systemEnv.snapshotFile });
  }

  // the collector's view: the real ingest endpoint with the project key, no session
  const collector = await playwright.request.newContext({ baseURL: systemEnv.baseUrl });
  for (const batch of spikeBatches()) {
    const response = await collector.post('/api/v1/ingest/batches', {
      data: batch,
      headers: { Authorization: `Bearer ${project.accessKey}` },
    });
    expect(response.status(), await response.text()).toBe(202);
  }
  await collector.dispose();

  // qopt-worker analyses after the Kafka event; with the copy: 1 N+1 and 2 full scans (PetClinicAnalysisIT), and
  // always the chatty owner list (CHATTY_REQUEST, CatalogChecksIT)
  const expected = systemEnv.snapshotFile ? 4 : 2;
  await expect
    .poll(
      async () => {
        const response = await page.context().request.get(`/api/v1/projects/${project.id}/analyses/latest`);
        if (response.status() !== 200) return -1;
        return ((await response.json()) as AnalysisSummary).problemsDetected;
      },
      { timeout: 180_000, intervals: [2_000], message: 'problems detected by the latest analysis' },
    )
    .toBeGreaterThanOrEqual(expected);
});

test('projects and problems show the analysed data', async () => {
  await page.goto('/projects');
  const projects = new ProjectsPage(page);
  await expect(projects.table.getByRole('row', { name: new RegExp(project.name) })).toBeVisible();

  const problems = new ProblemsPage(page);
  await problems.goto(project.id);
  await expect(problems.heading).toBeVisible();
  await expect(problems.rows).toHaveCount(systemEnv.snapshotFile ? 4 : 2);
  // the N+1 on visits of PetClinicAnalysisIT: 17 repeats at most, found in OwnerController.processFindForm()
  const nPlusOne = problems.rows.filter({ hasText: 'Same query repeated: visits' });
  await expect(nPlusOne).toContainText('OwnerController.processFindForm()');
  // the table shows calls and share of time (ADR 0061); the summary is in the API
  const list = await SessionApi.of(page).get<{ items: { summary: string }[] }>(
    `/projects/${project.id}/problems?type=N_PLUS_ONE`,
  );
  expect(list.items.map((p) => p.summary)).toContain('17 repeated queries per request');
  if (systemEnv.snapshotFile) {
    await problems.filter('Type', 'Full table scan');
    await expect(problems.rows).toHaveCount(2);
    await problems.filter('Type', 'All');
  }
  // the rows show the place in code, not the summary (ADR 0061): the headline of the pane has the repeat count (ADR 0081)
  const title = 'Same query repeated: visits';
  await problems.openProblem(title);
  await expect(ProblemDetails.pane(page, title).title).toHaveText(
    'The same query runs 17 times in one request',
  );
});

test('the N+1 suggestion written by the worker opens and can be verified', async () => {
  // defect E2E-1 (docs/testing/e2e-petclinic-2026-11-27): every N+1 suggestion stored by the worker answered 500
  // on these operations, so the problem pane was empty and the Verify page blank
  const api = SessionApi.of(page);
  const list = await api.get<{ items: { id: number }[] }>(`/projects/${project.id}/problems?type=N_PLUS_ONE`);
  expect(list.items).toHaveLength(1);
  const problem = await api.get<ProblemDetail & { suggestions: { id: number; kind: string }[] }>(
    `/problems/${list.items[0].id}`,
  );
  const suggestionId = problem.suggestions.find((s) => s.kind === 'N_PLUS_ONE_FIX')?.id;
  expect(suggestionId, 'N+1 suggestion of the problem').toBeDefined();
  const suggestion = await api.get<{ change: string; diff: string }>(`/suggestions/${suggestionId}`);
  // the change and the diff are code (ADR 0033): snippets, the statement and its after-variant; no prose
  expect(suggestion.change).toBe('@BatchSize(size = 32) on pets -> visits.pet_id');
  expect(suggestion.diff.split('\n').slice(0, 3)).toEqual([
    '+@BatchSize(size = 32)',
    '+spring.jpa.properties.hibernate.default_batch_fetch_size=32',
    '+left join fetch pets.visits',
  ]);
  await api.get(`/suggestions/${suggestionId}/verification-options`);

  // the same in the SPA: the problem shows the suggestion, and its Verify form opens
  await page.goto(`/projects/${project.id}/problems/${problem.id}?view=full`);
  const details = ProblemDetails.fullPage(page);
  await expect(details.title).toBeVisible();
  await expect(details.root).toContainText('@BatchSize(size = 32) on pets -> visits.pet_id');
  await expect(details.addToPlan).toBeVisible();
  await page.goto(`/projects/${project.id}/suggestions/${suggestionId}/verify`);
  await expect(new VerifyPage(page).heading).toBeVisible();
});

test('a verification of the index suggestion reaches a final status', async () => {
  test.skip(!systemEnv.snapshotFile, 'needs a database copy (QOPT_SYSTEM_SNAPSHOT)');
  // Of the two full scans on owners, the count statement: its recorded parameter shapes match its placeholders.
  // The list statement of the spike data carries a second shape for the masked ESCAPE literal, which the worker
  // refuses to replay (REFUSED, a final status too, seen on 2026-11-25).
  const api = SessionApi.of(page);
  const list = await api.get<{ items: { id: number }[] }>(`/projects/${project.id}/problems?type=FULL_SCAN`);
  const details = await Promise.all(list.items.map((p) => api.get<ProblemDetail>(`/problems/${p.id}`)));
  const count = details.find((p) => p.query.startsWith('select count('));
  expect(count, 'full scan of the owner count statement').toBeDefined();

  await page.goto(`/projects/${project.id}/problems/${count!.id}?view=full`);
  const problem = ProblemDetails.fullPage(page);
  await expect(problem.title).toBeVisible();
  await expect(problem.testNow).toBeVisible();
  const suggestion = (
    await api.get<ProblemDetail & { suggestions: { id: number }[] }>(`/problems/${count!.id}`)
  ).suggestions[0];
  await page.goto(`/projects/${project.id}/suggestions/${suggestion.id}/verify`);

  const verify = new VerifyPage(page);
  await expect(verify.heading).toBeVisible();
  // the copy registered above, shown by its name without the extension
  const copyName = systemEnv.snapshotFile.replace(/\.dump$/, '');
  const copy = verify.databaseCopy.locator('option', { hasText: copyName });
  await verify.databaseCopy.selectOption({ label: (await copy.textContent()) ?? copyName });
  await verify.start.click();

  const progress = new VerificationPage(page);
  await expect(page).toHaveURL(/\/verifications\/\d+/);
  const id = Number(/\/verifications\/(\d+)/.exec(page.url())?.[1]);
  // restore of the copy, warm-up and measured runs on the worker
  await expect
    .poll(async () => (await SessionApi.of(page).get<Verification>(`/verifications/${id}`)).status, {
      timeout: 8 * 60_000,
      intervals: [5_000],
      message: `status of verification ${id}`,
    })
    .toMatch(new RegExp(`^(${FINAL.join('|')})$`));
  const final = (await SessionApi.of(page).get<Verification>(`/verifications/${id}`)).status;
  test.info().annotations.push({ type: 'verification', description: `${id}: ${final}` });
  // the count statement on the 20,000-owner copy is replayed and measured (DONE on 2026-11-25, about 13 s)
  expect(final, 'final status of the verification').toBe('DONE');
  await page.reload();
  await expect(progress.answer).toBeVisible();
});
