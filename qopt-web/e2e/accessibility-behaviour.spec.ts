import { expect, test, type Page } from '@playwright/test';
import { SignInPage } from './pages';

/*
 * Behaviour that axe cannot see (UX specification section 12, rows 6, 8 and 17; accessibility report section 1.1):
 * the order of Tab stops by region, focus in and after the decision dialogs, and what the status regions say.
 */

/** Region of each Tab stop, collapsed so that consecutive stops in the same region count once. */
async function tabRegions(page: Page, presses: number): Promise<string[]> {
  const regions: string[] = [];
  for (let i = 0; i < presses; i++) {
    await page.keyboard.press('Tab');
    const region = await page.evaluate(() => {
      const el = document.activeElement;
      if (!el || el === document.body) return 'end';
      if (el.closest('.skip-link, [href="#main"]')) return 'skip link';
      const r = el.closest('nav[aria-label="Breadcrumb"], aside, header, [role="search"], form, table, main');
      if (!r) return 'other';
      if (r.matches('aside')) return `aside: ${r.getAttribute('aria-label')?.split(':')[0] ?? ''}`;
      if (r.matches('nav')) return 'breadcrumb';
      return r.tagName.toLowerCase();
    });
    if (regions.at(-1) !== region) regions.push(region);
    if (region === 'end') break;
  }
  return regions;
}

test('focus order on Problems: sidebar, header, filters, table, then the detail pane', async ({ page }) => {
  await SignInPage.as(page, 'techLead', '/projects/1/problems');
  await expect(page.getByRole('link', { name: 'Same query repeated: visits' })).toBeVisible();
  await page.keyboard.press('Tab'); // skip link is the first stop of the page (checked in accessibility.spec)
  const order = await tabRegions(page, 40);
  expect(order.indexOf('aside: Main menu')).toBe(0);
  expect(order.indexOf('header')).toBeGreaterThan(0);
  expect(order.indexOf('main')).toBeGreaterThan(order.indexOf('header'));
  expect(order.indexOf('table')).toBeGreaterThan(order.indexOf('main'));

  // The detail pane comes after the list; Enter moves focus to its headline, Esc returns it to the row.
  const row = page.getByRole('link', { name: 'Same query repeated: visits' });
  await row.focus();
  await page.keyboard.press('Enter');
  const pane = page.getByRole('complementary', { name: /^Details:/ });
  await expect(
    pane.getByRole('heading', { name: 'The same query runs 14 times in one request' }),
  ).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(pane.locator(':focus')).toHaveCount(1);
  await page.keyboard.press('Escape');
  await expect(row).toBeFocused();
});

test('focus order on Verification result: the fix, the answer, the decision, then the evidence', async ({
  page,
}) => {
  await SignInPage.as(page, 'techLead', '/projects/1/verifications/301');
  await expect(page.getByRole('button', { name: 'Accept', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Copy the fix' }).focus();
  const names: string[] = [];
  for (let i = 0; i < 4; i++) {
    await page.keyboard.press('Tab');
    names.push(
      await page.evaluate(
        () => document.activeElement?.getAttribute('aria-label') ?? document.activeElement?.textContent ?? '',
      ),
    );
  }
  expect(names).toEqual(['More information', 'Reject', 'Accept', 'Numbers']);
});

test('decision dialogs: focus starts inside, stays inside, Esc returns it, and a decision keeps it on the panel', async ({
  page,
}) => {
  await SignInPage.as(page, 'techLead', '/projects/1/verifications/301');
  await expect(page.getByRole('heading', { level: 1, name: 'Load visits in batches' })).toBeVisible();
  const reject = page.getByRole('button', { name: 'Reject', exact: true });
  for (const name of ['Accept', 'Reject']) {
    const trigger = page.getByRole('button', { name, exact: true });
    await trigger.focus();
    await page.keyboard.press('Enter');
    const dialog = page.getByRole('dialog');
    await expect(dialog.getByRole('textbox')).toBeFocused();
    for (let i = 0; i < 4; i++) {
      await page.keyboard.press('Tab');
      // The page behind is inert: focus is in the dialog or, past its last button, in the browser's own controls.
      expect(
        await page.evaluate(() => {
          const el = document.activeElement;
          return !el || el === document.body || Boolean(el.closest('dialog'));
        }),
      ).toBe(true);
    }
    await page.keyboard.press('Escape');
    await expect(dialog).toBeHidden();
    await expect(trigger).toBeFocused();
  }

  // Reject: the buttons are replaced by "Reopen"; focus moves to the line that states the decision, not to the page body.
  await reject.focus();
  await page.keyboard.press('Enter');
  await page.keyboard.type('Too risky for this release.');
  await page.getByRole('dialog').getByRole('button', { name: 'Reject' }).click();
  await expect(page.getByRole('heading', { level: 2, name: 'Rejected' })).toBeFocused();
  await expect(page.getByText('Suggestion rejected. The reason is saved in the history.')).toBeVisible();
  await page.keyboard.press('Tab');
  await expect(page.getByRole('button', { name: 'Reopen' })).toBeFocused();

  // Reopen (C-04): the safe choice has focus; after confirming, focus again stays on the panel.
  await page.keyboard.press('Enter');
  await expect(page.getByRole('dialog').getByRole('button', { name: 'Cancel' })).toBeFocused();
  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByRole('heading', { level: 2, name: 'Accept this fix?' })).toBeFocused();
});

test('a filter change keeps focus on the filter and announces the number of problems', async ({ page }) => {
  await SignInPage.as(page, 'techLead', '/projects/1/problems');
  await expect(page.getByRole('link', { name: 'Same query repeated: visits' })).toBeVisible();
  await page.getByRole('button', { name: 'Filters' }).click();
  const type = page.getByLabel('Type', { exact: true });
  await type.focus();
  await type.selectOption({ label: 'Full table scan' });
  await expect(type).toBeFocused();
  const rows = await page.locator('main table tbody tr').count();
  await expect(page.locator('[data-announcer]')).toHaveText(
    `${rows} ${rows === 1 ? 'problem' : 'problems'} shown.`,
  );
});

test('the reason counter is announced at the limit, not on every key', async ({ page }) => {
  await SignInPage.as(page, 'techLead', '/projects/1/verifications/301');
  await page.getByRole('button', { name: 'Reject', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('textbox').fill('Too risky.');
  await expect(dialog.getByText('10 / 500')).toBeVisible();
  const live = dialog.locator('[aria-live]');
  await expect(live).toHaveText('');
  await dialog.getByRole('textbox').fill('x'.repeat(501));
  await expect(live).toHaveText('More than 500 characters.');
});

test('verification progress is announced from a status region that outlives the page', async ({ page }) => {
  await SignInPage.as(page, 'developer', '/projects/1/suggestions/201/verify');
  await expect(page.getByRole('heading', { level: 1, name: 'Verify suggestion' })).toBeVisible();
  // Record each text the app's status region takes, from before the page switches to SCR-08.
  await page.evaluate(() => {
    const said: string[] = [];
    (window as unknown as { said: string[] }).said = said;
    new MutationObserver(() => {
      const region = document.querySelector('[data-announcer]');
      const text = region?.textContent ?? null;
      if (text && said.at(-1) !== text) said.push(text);
    }).observe(document.body, { subtree: true, childList: true, characterData: true });
  });
  await page.getByRole('button', { name: /Start verification/ }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Verification progress' })).toBeVisible();
  await expect
    .poll(() => page.evaluate(() => (window as unknown as { said: string[] }).said.slice(0, 2)), {
      timeout: 20_000,
    })
    .toEqual(['Waiting for a free worker', 'Step 1 of 4: Starting a fresh database copy']);
});
