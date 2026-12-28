import { expect, test } from '@playwright/test';
import { SignInPage } from './pages';

/**
 * Expanded execution plans with long lines (an N+1 batch with 50 keys in an IN list) stay inside their block: the tree
 * wraps the condition, the raw JSON scrolls on its own, and the page never becomes wider than the window (front-end
 * review, recommendation 1; ADR 0043).
 */
for (const width of [1440, 1024, 390]) {
  test(`expanded plans with long lines do not widen the page at ${width} px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 900 });
    await SignInPage.as(page, 'techLead', '/projects/1/verifications/301');
    await expect(page.getByRole('heading', { level: 1, name: 'Load visits in batches' })).toBeVisible();
    await page.getByRole(width < 600 ? 'button' : 'tab', { name: 'What changed' }).click();
    await page.locator('summary', { hasText: 'PostgreSQL plans' }).click();
    const batch = page.getByRole('region', { name: 'Plans of child -> batch' });
    const after = batch.getByRole('region', { name: 'Plan after' });
    await expect(after.getByRole('definition').filter({ hasText: "pet_id = ANY ('{1,2,3" })).toBeVisible();

    const pageWidth = () =>
      page.evaluate(() => ({
        scroll: document.documentElement.scrollWidth,
        client: document.documentElement.clientWidth,
      }));
    let size = await pageWidth();
    expect(size.scroll).toBeLessThanOrEqual(size.client);

    // The raw JSON keeps its lines; its block scrolls on its own.
    await after.locator('summary', { hasText: 'Show JSON' }).click();
    const raw = after.locator('pre');
    await expect(raw).toBeVisible();
    size = await pageWidth();
    expect(size.scroll).toBeLessThanOrEqual(size.client);
    const box = await raw.boundingBox();
    expect(box!.x + box!.width).toBeLessThanOrEqual(width);
    const own = await raw.evaluate((el) => ({ scroll: el.scrollWidth, client: el.clientWidth }));
    expect(own.scroll).toBeGreaterThan(own.client);
  });
}
