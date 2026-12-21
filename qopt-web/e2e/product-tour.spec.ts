import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { SignInPage } from './pages';

// A browser that has never seen the tour (the configuration marks the demo users as having seen it).
test.use({ storageState: { cookies: [], origins: [] } });

test('the first visit opens the tour, which highlights each section and ends at the account menu', async ({
  page,
}) => {
  const shell = await SignInPage.as(page, 'developer', '/projects/1/problems');
  const tour = page.getByRole('dialog', { name: 'Welcome to Query Optimizer' });
  await expect(tour).toBeVisible();
  // The welcome step points at nothing: its card is in the middle of the screen.
  const box = (await page.locator('[data-product-tour] [data-placed]').boundingBox())!;
  const viewport = page.viewportSize()!;
  expect(Math.abs(box.x + box.width / 2 - viewport.width / 2)).toBeLessThan(4);
  expect(Math.abs(box.y + box.height / 2 - viewport.height / 2)).toBeLessThan(4);
  await tour.getByRole('button', { name: 'Start the tour' }).click();

  const dialog = page.locator('dialog[data-product-tour]');
  const card = dialog.locator('[data-placed]');
  for (const title of ['Your project', 'Problems', 'Suggestions', 'Verifications', 'Connect your project']) {
    await expect(dialog.getByRole('heading', { name: title, exact: true })).toBeFocused();
    await expect(card).toHaveAttribute('data-placed', 'target');
    await dialog.getByRole('button', { name: 'Next' }).click();
  }
  await expect(dialog.getByRole('heading', { name: 'Your account' })).toBeFocused();
  await dialog.getByRole('button', { name: 'Finish' }).click();
  await expect(page.locator('dialog[data-product-tour][open]')).toHaveCount(0);

  // Seen once: it does not open again after a reload.
  await page.reload();
  await expect(shell.title('Problems')).toBeVisible();
  await page.waitForTimeout(800);
  await expect(page.locator('dialog[data-product-tour][open]')).toHaveCount(0);
});

test('the connection step leads to the connection steps of the project', async ({ page }) => {
  await SignInPage.as(page, 'techLead', '/projects/1/problems');
  const tour = page.getByRole('dialog', { name: 'Welcome to Query Optimizer' });
  await expect(tour).toBeVisible();
  await page.keyboard.press('ArrowRight');
  for (let i = 0; i < 4; i += 1) await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('heading', { name: 'Connect your project' })).toBeVisible();
  await page.getByRole('link', { name: 'Open connection steps' }).click();
  await expect(page).toHaveURL(/\/projects\/1\/settings\/connection$/);
  // The tour continues over the connection page with the account menu, then closes.
  const dialog = page.locator('dialog[data-product-tour]');
  await expect(dialog.getByRole('heading', { name: 'Your account' })).toBeFocused();
  await dialog.getByRole('button', { name: 'Finish' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Project settings' })).toBeVisible();
});

for (const scheme of ['light', 'dark'] as const) {
  test(`the tour card has no WCAG 2.2 AA violations (${scheme})`, async ({ page }) => {
    await page.emulateMedia({ colorScheme: scheme });
    await SignInPage.as(page, 'admin', '/projects/1/problems');
    const dialog = page.locator('dialog[data-product-tour]');
    await dialog.getByRole('button', { name: 'Start the tour' }).click();
    for (let i = 0; i < 4; i += 1) await dialog.getByRole('button', { name: 'Next' }).click();
    await expect(dialog.getByRole('heading', { name: 'Connect your project' })).toBeFocused();
    const result = await new AxeBuilder({ page })
      .include('[data-product-tour]')
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
      .analyze();
    expect(result.violations.map((v) => `${v.id}: ${v.nodes.length}`)).toEqual([]);
  });
}
