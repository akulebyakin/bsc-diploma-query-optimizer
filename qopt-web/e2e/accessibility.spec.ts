import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { ProblemsPage, SignInPage } from './pages';

const pages = [
  {
    name: 'Problems with the detail pane',
    path: '/projects/1/problems/101',
    ready: 'The same query runs 14 times in one request',
  },
  { name: 'Verification result', path: '/projects/1/verifications/301', ready: 'Load visits in batches' },
  { name: 'Connection', path: '/projects/1/settings/connection', ready: 'Project settings' },
  { name: 'Live with an open endpoint', path: '/projects/1/live?endpoint=GET+%2Fowners', ready: 'Live' },
  { name: 'Rejected problems', path: '/projects/1/problems?status=WONT_FIX', ready: 'Problems' },
  { name: 'Fixed', path: '/projects/1/fixed', ready: 'Fixed' },
];

for (const scheme of ['light', 'dark'] as const) {
  test(`sign-in page has no WCAG 2.2 AA violations (${scheme})`, async ({ page }) => {
    await page.emulateMedia({ colorScheme: scheme });
    await new SignInPage(page).goto();
    const result = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
      .analyze();
    expect(result.violations.map((v) => `${v.id}: ${v.nodes.length}`)).toEqual([]);
  });

  test(`demo sign-in page has no WCAG 2.2 AA violations (${scheme})`, async ({ page }) => {
    await page.emulateMedia({ colorScheme: scheme });
    const signIn = new SignInPage(page);
    await signIn.goto();
    await signIn.continue.click();
    await expect(signIn.demoHeading).toBeVisible();
    const result = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
      .analyze();
    expect(result.violations.map((v) => `${v.id}: ${v.nodes.length}`)).toEqual([]);
  });

  for (const p of pages) {
    test(`${p.name} has no WCAG 2.2 AA violations (${scheme})`, async ({ page }) => {
      await page.emulateMedia({ colorScheme: scheme, reducedMotion: 'reduce' });
      await SignInPage.as(page, 'techLead', p.path);
      await expect(page.getByRole('heading', { name: p.ready }).first()).toBeVisible();
      const result = await new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();
      expect(
        result.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`),
      ).toEqual([]);
    });
  }
}

test('keyboard: open a problem with Enter, step with arrows, close with Esc back to the row', async ({
  page,
}) => {
  await SignInPage.as(page, 'developer', '/projects/1/problems');
  const problems = new ProblemsPage(page);
  const first = problems.problemLink('Same query repeated: visits');
  await first.focus();
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/problems\/101/);
  await first.focus();
  await page.keyboard.press('ArrowDown');
  await expect(page).toHaveURL(/problems\/102/);
  await expect(
    page.getByRole('heading', { level: 2, name: /^The database reads all .* rows of owners$/ }),
  ).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(page).toHaveURL(/problems$/);
  await expect(problems.problemLink('Search without an index: owners')).toBeFocused();
});

test('motion stops when the system asks for reduced motion', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await SignInPage.as(page, 'developer', '/projects/1/problems/101');
  const duration = await page.evaluate(() =>
    getComputedStyle(document.documentElement).getPropertyValue('--motion-duration-base').trim(),
  );
  expect(duration).toBe('0ms');
});

test('phone: sections are in the bottom tab bar and the page does not scroll sideways', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 });
  const shell = await SignInPage.as(page, 'developer', '/projects/1/problems');
  await expect(shell.title('Problems')).toBeVisible();
  await expect(page.getByRole('complementary', { name: 'Main menu' })).toHaveCount(0);
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow).toBeLessThanOrEqual(0);
  await shell.openSection('Fix plan');
  await expect(shell.title('Fix plan')).toBeVisible();
  await expect(shell.section('Fix plan')).toHaveAttribute('aria-current', 'page');
});
