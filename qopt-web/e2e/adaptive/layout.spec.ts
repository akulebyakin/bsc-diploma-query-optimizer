import { expect, test } from '@playwright/test';
import { SignInPage } from '../pages';
import { deviceOf, layoutProblems, useScheme } from './checks';
import { openScreen, screens } from './screens';

test.describe('navigation of the device class (ADR 0014)', () => {
  test('uses the navigation pattern of the class and keeps the destinations', async ({ page }, info) => {
    const { navigation } = deviceOf(info);
    await useScheme(page, 'light');
    await SignInPage.as(page, 'developer', '/projects/1/problems');
    const sections = page.getByRole('navigation', { name: 'Sections' });
    await expect(sections).toBeVisible();
    const names = await sections.getByRole('link').evaluateAll((links) =>
      links.map(
        (a) =>
          a.getAttribute('aria-label') ??
          // The counts next to the names are decoration for the eye (ADR 0061), hidden from the accessible name.
          Array.from(a.querySelectorAll(':scope > :not([aria-hidden="true"])'))
            .map((n) => n.textContent)
            .join('')
            .trim(),
      ),
    );
    // On phones and watches the catalogue opens from Problems instead of the bar (ADR 0084).
    const catalogue = navigation === 'sidebar' || navigation === 'rail' ? ['Problem types'] : [];
    expect(names).toEqual([
      'Problems',
      'Fix plan',
      'Fixed',
      'Live',
      'Versions',
      'Project settings',
      ...catalogue,
    ]);
    await expect(page.locator(`[data-navigation="${navigation}"]`)).toHaveCount(1);
  });

  test('shows Administration to the Administrator only', async ({ page }) => {
    await SignInPage.as(page, 'admin', '/projects/1/problems');
    const sections = page.getByRole('navigation', { name: 'Sections' });
    await expect(sections.getByRole('link', { name: 'Administration' })).toBeVisible();
  });

  test('opens a problem in a pane or as a full page, as the class allows', async ({ page }, info) => {
    const { panes } = deviceOf(info);
    await SignInPage.as(page, 'developer', '/projects/1/problems/101');
    await expect(
      page.getByRole('heading', { name: 'The same query runs 14 times in one request' }),
    ).toBeVisible();
    const list = page.getByRole('table', { name: /Problems/ });
    if (panes === 1) await expect(list).toHaveCount(0);
    else await expect(list).toBeVisible();
    if (panes === 3) {
      const pane = page.getByRole('complementary', { name: /Details:/ });
      const where = await pane.getByRole('heading', { name: 'Where in the code' }).boundingBox();
      const fix = await pane.getByRole('heading', { name: 'Choose a fix' }).boundingBox();
      expect(fix!.x).toBeGreaterThan(where!.x + where!.width);
    }
  });
});

for (const screen of screens) {
  test(`${screen.name}: nothing overflows, overlaps or is clipped; touch targets are 44 px`, async ({
    page,
  }, info) => {
    const { touch, navigation } = deviceOf(info);
    // The watch is a read-only status view (I-11): it has no actions, so no dialogs to open.
    test.skip(navigation === 'icon-row' && Boolean(screen.open), 'no actions on the watch');
    await useScheme(page, 'light');
    await openScreen(page, screen);
    expect(await layoutProblems(page, { touch })).toEqual([]);
    // The last content of the page can be scrolled out from under the bottom tab bar.
    await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
    const covered = await page.evaluate(() => {
      const bar = document.querySelector('nav[data-count]');
      const main = document.querySelector('main');
      if (!bar || !main || document.querySelector('dialog[open]')) return false;
      const last = Array.from(main.querySelectorAll('*'))
        // Content of a closed <details> has a box, but it is not shown.
        .filter((el) => el.closest('summary') ?? !el.closest('details:not([open])'))
        .filter((el) => el.getBoundingClientRect().height > 0)
        .pop();
      return Boolean(last && last.getBoundingClientRect().bottom > bar.getBoundingClientRect().top + 1);
    });
    expect(covered).toBe(false);
  });
}

test('Fix plan with a fix, from the code to the live check: the same rules', async ({ page }, info) => {
  const { touch, navigation } = deviceOf(info);
  test.skip(navigation === 'icon-row', 'no actions on the watch');
  await SignInPage.as(page, 'techLead', '/projects/1/problems/101?view=full');
  await page.getByRole('button', { name: 'Add to plan' }).click();
  await page.getByRole('main').getByRole('link', { name: 'Open Fix plan' }).click();
  const code = page.getByRole('region', { name: 'Change the code' });
  await expect(code).toBeVisible();
  expect(await layoutProblems(page, { touch })).toEqual([]);
  await code.getByRole('button', { name: 'Check live' }).click();
  await page.getByRole('button', { name: 'Yes, check live' }).click();
  await expect(page.getByRole('region', { name: 'Check live' })).toBeVisible();
  expect(await layoutProblems(page, { touch })).toEqual([]);
});

test.describe('watch (ADR 0014, I-11)', () => {
  test('fits the six sections of the Administrator in two rows of three', async ({ page }, info) => {
    test.skip(deviceOf(info).navigation !== 'icon-row', 'watch only');
    await SignInPage.as(page, 'admin', '/projects/1/problems');
    const tops = await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link')
      .evaluateAll((links) => links.map((a) => Math.round(a.getBoundingClientRect().top)));
    expect(tops).toHaveLength(6);
    expect(tops.filter((top) => top === tops[0])).toHaveLength(3);
    expect(new Set(tops).size).toBe(2);
  });

  test('shows the connection read-only, without "Create new key"', async ({ page }, info) => {
    test.skip(deviceOf(info).navigation !== 'icon-row', 'watch only');
    await SignInPage.as(page, 'admin', '/projects/1/settings/connection');
    await page.getByText(/^Access key ending in/).click();
    await expect(page.getByRole('button', { name: 'Create new key' })).toBeHidden();
  });
});

test('the sticky action bar stays above the tab bar and inside the screen', async ({ page }, info) => {
  test.skip(deviceOf(info).navigation !== 'tab-bar', 'phones only');
  await SignInPage.as(page, 'developer', '/projects/1/suggestions/201/verify');
  const submit = page.getByRole('button', { name: 'Start verification' });
  await expect(submit).toBeVisible();
  // Scroll to the top of the form: from there on the bar is stuck to the bottom of the screen.
  await page
    .locator('form')
    .first()
    .evaluate((form) => form.scrollIntoView({ block: 'start' }));
  const { bar, tabs, height } = await page.evaluate(() => ({
    bar: document.querySelector('form [data-action]')!.getBoundingClientRect(),
    tabs: document.querySelector('nav[data-count]')!.getBoundingClientRect(),
    height: window.innerHeight,
  }));
  expect(bar.bottom).toBeLessThanOrEqual(tabs.top + 1);
  // In the bottom third of the screen, within thumb reach.
  expect(bar.top).toBeGreaterThan(height / 2);
});
