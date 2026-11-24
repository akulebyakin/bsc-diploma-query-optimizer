import { expect, test } from '@playwright/test';
import { signIn } from './helpers';

// SC2 (UX spec 4.2) and SC3 (4.3): from a slow endpoint to the problem, its tested suggestion and the result.
test('SC2: open a problem and see the verification result, then accept it as tech lead', async ({ page }) => {
  await signIn(page, 'tech.lead@example.org', '/projects/1/problems');

  // SC2.1: filter by endpoint; most expensive problem first
  await page.getByLabel('Endpoint').selectOption('GET /owners');
  await expect(page).toHaveURL(/endpoint=GET\+%2Fowners/);
  const rows = page.getByRole('row');
  await expect(rows.nth(1)).toContainText('Visits loaded one pet at a time');
  await expect(rows.nth(1)).toContainText('62%');

  // SC2.2: the detail pane with the repeat strip, the query and the place in code
  await page.getByRole('link', { name: 'Visits loaded one pet at a time' }).click();
  const pane = page.getByRole('complementary', { name: 'Details: Visits loaded one pet at a time' });
  await expect(pane).toBeVisible();
  await expect(
    pane.getByRole('img', {
      name: /21 queries; queries 4-6, 8-10, 12-13, 15-17, 19-21 are the same repeated query/,
    }),
  ).toBeVisible();
  await expect(pane.getByText('OwnerController.processFindForm()', { exact: false }).first()).toBeVisible();

  // SC2.5: the tested suggestion opens its result
  await pane.getByRole('link', { name: 'Open result' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Verification result' })).toBeVisible();
  const summary = page.getByRole('complementary', { name: 'Summary and decision' });
  await expect(summary.getByText('Improves', { exact: true }).first()).toBeVisible();
  await expect(
    summary.getByText(
      'The change makes the query faster, and the measurements are consistent enough to be sure.',
    ),
  ).toBeVisible();
  await expect(summary.getByText('4.6x faster')).toBeVisible();
  await expect(page.getByRole('img', { name: /10 runs before the change, median 14.2 ms/ })).toBeVisible();
  await expect(
    page.getByRole('img', { name: /Ratio after to before 0.22, 95% range 0.21 to 0.23/ }),
  ).toBeVisible();

  // Evidence on demand (SC3.3)
  await page.locator('summary', { hasText: 'Measured runs' }).click();
  await expect(page.getByRole('table', { name: /Measured runs/ }).getByRole('row')).toHaveCount(21);

  // SC3.4a: accept with a note
  await summary.getByRole('button', { name: 'Accept' }).click();
  const accept = page.getByRole('dialog', { name: 'Accept this suggestion?' });
  await accept.getByLabel('Note (optional)').fill('Clear gain on the owners search.');
  await accept.getByRole('button', { name: 'Accept' }).click();
  await expect(
    page.getByText('Suggestion accepted. Apply the change in your code or a migration.'),
  ).toBeVisible();
  await expect(summary.getByText('Accepted', { exact: true }).first()).toBeVisible();
  await expect(summary.getByRole('button', { name: 'Reopen decision' })).toBeVisible();
});

test('SC2: start a verification and follow its progress', async ({ page }) => {
  await signIn(page, 'developer@example.org', '/projects/1/problems/105?view=full');
  await expect(
    page.getByRole('heading', { level: 1, name: 'Visits filtered without an index' }),
  ).toBeVisible();
  await page.getByRole('link', { name: 'Verify' }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Verify suggestion' })).toBeVisible();
  // SC2-E1: runs out of range (V-08)
  const runs = page.getByRole('spinbutton', { name: 'Runs per variant' });
  await runs.fill('5');
  await runs.blur();
  await expect(
    page.getByText('Enter a whole number from 10 to 50. At least 10 runs are needed for a reliable verdict.'),
  ).toBeVisible();
  await page.getByRole('button', { name: 'More runs' }).click();
  await expect(runs).toHaveValue('10');

  await page.getByRole('button', { name: 'Start verification' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Verification progress' })).toBeVisible();
  await expect(
    page.getByText(
      'You can leave this page. The verification continues and its result appears under Verifications.',
    ),
  ).toBeVisible();
  await expect(page.locator('span', { hasText: /Step \d of 4/ })).toBeVisible({ timeout: 15_000 });
});
