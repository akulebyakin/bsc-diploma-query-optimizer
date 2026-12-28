import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page, type Route } from '@playwright/test';
import { SignInPage } from './pages';

/**
 * Query tuning assistant (ADR 0046). The demo build has no language model: its mock answers 503 and the panel says
 * the assistant is unavailable there. The chat flow runs with service workers blocked (so the mock does not start)
 * and every API call stubbed with the examples of the contract (docs/api/examples, captured from qopt-api with the
 * scripted test model of src/test, not a language model). The build is still the demo build, so a 503 reads as "the
 * static demo" and the button is shown without GET /assistant; the hidden-when-off case is a Vitest test
 * (src/features/ask-assistant).
 */
const AXE_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

test.describe('static demo', () => {
  for (const scheme of ['light', 'dark'] as const) {
    test(`says the assistant is unavailable and has no WCAG 2.2 AA violations (${scheme})`, async ({
      page,
    }) => {
      await page.emulateMedia({ colorScheme: scheme, reducedMotion: 'reduce' });
      await SignInPage.as(page, 'developer', '/projects/1/problems/101');
      await page.getByRole('button', { name: 'Ask AI' }).click();
      // The chat opens beside the problem details, in place of the list (ADR 0081).
      const chat = page.getByRole('region', { name: 'AI assistant' });
      await expect(chat.getByText('The AI assistant is unavailable in the static demo.')).toBeVisible();
      await expect(chat.getByRole('article')).toHaveCount(0);
      await expect(chat.getByRole('button', { name: 'Try again' })).toHaveCount(0);
      const result = await new AxeBuilder({ page }).withTags(AXE_TAGS).analyze();
      expect(
        result.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`),
      ).toEqual([]);
    });
  }
});

const examples = resolve(process.cwd(), '../docs/api/examples');
const example = (file: string): unknown =>
  (JSON.parse(readFileSync(resolve(examples, file), 'utf8')) as { value: unknown }).value;

/** GET and POST answers of the stubbed API, keyed by "METHOD path-pattern". */
const stubs: [string, RegExp, number, string][] = [
  ['GET', /^\/session$/, 200, 'getSession/200-signed-in.json'],
  ['GET', /^\/projects$/, 200, 'listProjects/200-projects.json'],
  ['GET', /^\/projects\/1$/, 200, 'getProject/200-project.json'],
  ['GET', /^\/projects\/1\/connection$/, 200, 'getConnection/200-receiving.json'],
  ['GET', /^\/projects\/1\/endpoints$/, 200, 'listEndpoints/200-endpoints.json'],
  ['GET', /^\/projects\/1\/problems$/, 200, 'listProblems/200-last-7-days.json'],
  ['GET', /^\/problems\/3$/, 200, 'getProblem/200-n-plus-one.json'],
  // The place in the code opens in GitHub (ADR 0106).
  ['GET', /^\/problems\/3\/code-place$/, 200, 'getCodePlace/200-line.json'],
  // The list of problems shows the best tested fix (ADR 0107).
  ['GET', /^\/projects\/1\/suggestions$/, 200, 'listSuggestions/200-suggestions.json'],
  ['GET', /^\/projects\/1\/verifications$/, 200, 'listVerifications/200-verifications.json'],
  // ... the fix plan (ADR 0091)
  ['GET', /^\/projects\/1\/fix-plan$/, 200, 'getFixPlan/200-one-accepted.json'],
  // ... and the problem types (ADR 0084).
  ['GET', /^\/problem-types$/, 200, 'listProblemTypes/200-problem-types.json'],
  ['GET', /^\/assistant$/, 200, 'getAssistant/200-on.json'],
  ['POST', /^\/projects\/1\/assistant\/conversations$/, 201, 'createConversation/201-pinned.json'],
];

async function stubApi(page: Page, message: (body: Record<string, unknown>) => [number, string]) {
  const sent: Record<string, unknown>[] = [];
  const unmatched: string[] = [];
  await page.route('**/api/v1/**', async (route: Route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname.replace(/^.*\/api\/v1/, '');
    let status = 404;
    let file: string | undefined;
    if (request.method() === 'POST' && /^\/assistant\/conversations\/[^/]+\/messages$/.test(path)) {
      const body = request.postDataJSON() as Record<string, unknown>;
      sent.push(body);
      [status, file] = message(body);
    } else {
      const hit = stubs.find(([method, pattern]) => method === request.method() && pattern.test(path));
      if (hit) [, , status, file] = hit;
      else unmatched.push(`${request.method()} ${path}`);
    }
    await route.fulfill({
      status,
      contentType: status < 400 ? 'application/json' : 'application/problem+json',
      body: JSON.stringify(file ? example(file) : { status, code: 'NOT_FOUND', type: 'about:blank' }),
    });
  });
  return { sent, unmatched };
}

test.describe('chat with a stubbed API', () => {
  test.use({ serviceWorkers: 'block' });

  test('explains the problem, sends a Cyrillic question and repeats it after the rate limit', async ({
    page,
  }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    let messages = 0;
    const api = await stubApi(page, (body) => {
      messages += 1;
      if (messages === 2) return [429, 'sendMessage/429-rate-limited.json'];
      return [
        200,
        body.text
          ? 'sendMessage/200-two-tools-in-russian.json'
          : 'sendMessage/200-explained-with-a-tool.json',
      ];
    });
    await page.goto('/projects/1/problems/3');
    await page.getByRole('button', { name: 'Ask AI' }).click();
    const chat = page.getByRole('region', { name: 'AI assistant' });
    // It opens with the ready questions and asks nothing by itself.
    await chat.getByRole('button', { name: 'Explain this problem' }).click();
    const answers = chat.getByRole('article', { name: 'Answer of the assistant' });
    await expect(answers).toHaveCount(1);
    await expect(answers.first().getByText('Generated, not tested')).toBeVisible();
    expect(api.sent[0]).toEqual({ template: 'EXPLAIN_N_PLUS_ONE', language: 'EN' });

    const question = 'Почему этот запрос выполняется так часто?';
    await chat.getByLabel('Your question').fill(question);
    await chat.getByRole('button', { name: 'Send' }).click();
    const alert = chat.getByRole('alert');
    await expect(alert).toContainText('Try again in 53 seconds');
    await alert.getByRole('button', { name: 'Try again' }).click();
    await expect(answers).toHaveCount(2);
    await expect(answers.nth(1)).toHaveAttribute('lang', 'ru');
    expect(api.sent.slice(1)).toEqual([{ text: question }, { text: question }]);

    const result = await new AxeBuilder({ page })
      .include('[data-assistant-open]')
      .withTags(AXE_TAGS)
      .analyze();
    expect(result.violations.map((v) => v.id)).toEqual([]);
    expect(api.unmatched).toEqual([]);
  });
});
