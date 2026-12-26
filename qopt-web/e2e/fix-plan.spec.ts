import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { SignInPage } from './pages';

/** From a problem to changed code that works (SCR-19, ADR 0091), on the mock API. */
test('takes a fix through the plan', async ({ page }) => {
  await SignInPage.as(page, 'techLead', '/projects/1/problems/101');
  await page.getByRole('button', { name: 'Add to plan: Load visits in batches' }).click();
  await page.getByRole('link', { name: 'In plan: Load visits in batches' }).click();
  await page.getByRole('button', { name: 'Accept 1 fix' }).click();
  const code = page.getByRole('region', { name: 'Change the code' });
  await expect(code.getByLabel('Text for Claude Code')).toContainText('Load visits in batches');
  const axe = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag22aa']).analyze();
  expect(axe.violations.map((v) => `${v.id}: ${v.nodes.length}`)).toEqual([]);
  await code.getByRole('button', { name: 'Code is changed' }).click();
  await expect(page.getByText('Works live')).toBeVisible({ timeout: 20_000 });
});
